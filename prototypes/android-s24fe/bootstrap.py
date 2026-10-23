"""DISCARDABLE Android experiment: portable tools, pinned inputs, no global PATH edits."""
from __future__ import annotations

import argparse
import concurrent.futures
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import tarfile
import urllib.request
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parent
CACHE = Path(os.environ['LOCALAPPDATA']) / 'VoxLibris' / 'android-experiment'
SDK = CACHE / 'sdk'
DOWNLOADS = CACHE / 'downloads'


def fetch(url, name, checksum=None, algorithm='sha256'):
    dest = DOWNLOADS / name
    dest.parent.mkdir(parents=True, exist_ok=True)
    if not dest.exists():
        print(f'Downloading {name}', flush=True)
        temp = dest.with_suffix(dest.suffix + '.partial')
        with urllib.request.urlopen(url, timeout=120) as src, temp.open('wb') as out:
            shutil.copyfileobj(src, out, 1024 * 1024)
        temp.replace(dest)
    digest = hashlib.file_digest(dest.open('rb'), algorithm).hexdigest()
    if checksum and digest.lower() != checksum.lower():
        raise RuntimeError(f'Checksum mismatch: {dest}')
    return dest


def prepare():
    from prepare_corpus import main as prepare_corpus
    prepare_corpus()
    DOWNLOADS.mkdir(parents=True, exist_ok=True)
    repo = ET.fromstring(urllib.request.urlopen('https://dl.google.com/android/repository/repository2-1.xml').read())
    package = next(p for p in repo.findall('remotePackage') if p.attrib['path'] == 'cmdline-tools;12.0')
    arc = next(a for a in package.findall('./archives/archive') if a.findtext('host-os') == 'windows')
    command_url = 'https://dl.google.com/android/repository/' + arc.findtext('./complete/url')
    command_sum = arc.findtext('./complete/checksum')
    gradle_url = 'https://services.gradle.org/distributions/gradle-8.9-bin.zip'
    gradle_sum = urllib.request.urlopen(gradle_url + '.sha256').read().decode().strip()
    release = json.loads(urllib.request.urlopen('https://api.github.com/repos/k2-fsa/sherpa-onnx/releases/tags/v1.13.8').read())
    aar_asset = next(a for a in release['assets'] if a['name'] == 'sherpa-onnx-1.13.8.aar')
    aar_sum = (aar_asset.get('digest') or '').removeprefix('sha256:') or None
    jobs = [
        (command_url, 'commandlinetools-win-12.zip', command_sum, 'sha1'),
        (gradle_url, 'gradle-8.9-bin.zip', gradle_sum, 'sha256'),
        (aar_asset['browser_download_url'], aar_asset['name'], aar_sum, 'sha256'),
        ('https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kokoro-multi-lang-v1_0.tar.bz2',
         'kokoro-multi-lang-v1_0.tar.bz2', None, 'sha256'),
    ]
    with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
        inputs = list(pool.map(lambda args: fetch(*args), jobs))
    command_target = SDK / 'cmdline-tools' / '12.0'
    if not (command_target / 'bin' / 'sdkmanager.bat').exists():
        with zipfile.ZipFile(inputs[0]) as z:
            z.extractall(CACHE / 'command-tools-unpack')
        command_target.parent.mkdir(parents=True, exist_ok=True)
        shutil.move(str(CACHE / 'command-tools-unpack' / 'cmdline-tools'), command_target)
    if not (CACHE / 'gradle-8.9' / 'bin' / 'gradle.bat').exists():
        with zipfile.ZipFile(inputs[1]) as z:
            z.extractall(CACHE)
    libs = ROOT / 'app' / 'libs'
    libs.mkdir(parents=True, exist_ok=True)
    shutil.copy2(inputs[2], libs / inputs[2].name)
    model_cache = CACHE / 'kokoro-multi-lang-v1_0'
    if not (model_cache / 'model.onnx').exists():
        with tarfile.open(inputs[3]) as t:
            t.extractall(CACHE, filter='data')
    assets = ROOT / 'app' / 'src' / 'main' / 'assets'
    model_target = assets / 'kokoro'
    model_target.mkdir(parents=True, exist_ok=True)
    for name in ['model.onnx', 'voices.bin', 'tokens.txt', 'LICENSE']:
        shutil.copy2(model_cache / name, model_target / name)
    shutil.copytree(model_cache / 'espeak-ng-data', model_target / 'espeak-ng-data', dirs_exist_ok=True)
    # Confirm exact identity of the selected vectors against the computer reference.
    import numpy as np
    reference = Path(os.environ['LOCALAPPDATA']) / 'VoxLibris/voice-prototype/models/voices-v1.0.bin'
    originals = np.load(reference)
    packed = np.fromfile(model_cache / 'voices.bin', dtype=np.float32).reshape(-1, 510, 1, 256)
    identity = {}
    for name, sid in [('pf_dora', 42), ('pm_alex', 43), ('pm_santa', 44)]:
        same = bool(np.array_equal(originals[name], packed[sid]))
        identity[name] = {'sid': sid, 'equal_reference_vector': same,
                          'sha256': hashlib.sha256(packed[sid].tobytes()).hexdigest()}
        if not same:
            raise RuntimeError(f'Voice identity differs from reference: {name}')
    audit = {'scope': 'DISCARDABLE; no Android measurements yet',
             'sherpa_version': '1.13.8', 'model_precision': 'FP32',
             'frontend': 'sherpa eSpeak pt-br; different pipeline from kokoro-onnx reference',
             'voices': identity, 'num_speakers': int(packed.shape[0]),
             'inputs': [{'url': args[0], 'file': p.name, 'bytes': p.stat().st_size,
                         'sha256': hashlib.file_digest(p.open('rb'), 'sha256').hexdigest(),
                         'upstream_checksum': args[2], 'upstream_checksum_algorithm': args[3]}
                        for args, p in zip(jobs, inputs)],
             'model_sha256': hashlib.file_digest((model_target / 'model.onnx').open('rb'), 'sha256').hexdigest()}
    (ROOT / 'inputs.json').write_text(json.dumps(audit, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    (assets / 'inputs.json').write_text(json.dumps(audit, ensure_ascii=False, indent=2), encoding='utf-8')
    (ROOT / 'local.properties').write_text('sdk.dir=' + SDK.as_posix() + '\n', encoding='utf-8')
    sdkmanager = command_target / 'bin' / 'sdkmanager.bat'
    print('Installing portable Android SDK components', flush=True)
    with (CACHE / 'sdk-install.log').open('w', encoding='utf-8') as log:
        subprocess.run([str(sdkmanager), f'--sdk_root={SDK}', '--licenses'], input=b'y\n' * 100, stdout=log, stderr=subprocess.STDOUT, check=True)
    subprocess.run([str(sdkmanager), f'--sdk_root={SDK}', 'platform-tools', 'platforms;android-35', 'build-tools;35.0.0'], check=True)
    print('Prepared; run bootstrap.py build', flush=True)


def build():
    env = os.environ.copy()
    env['ANDROID_HOME'] = str(SDK)
    env['GRADLE_USER_HOME'] = str(CACHE / 'gradle-home')
    subprocess.run([str(CACHE / 'gradle-8.9/bin/gradle.bat'), '--no-daemon', ':app:assembleDebug'], cwd=ROOT, env=env, check=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('action', choices=['prepare', 'build'])
    args = parser.parse_args()
    {'prepare': prepare, 'build': build}[args.action]()
