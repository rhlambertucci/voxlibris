"""USB helper for the explicitly authorized S24 FE experiment. No root or global settings edits."""
import argparse
from datetime import datetime
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys

sys.stdout.reconfigure(encoding='utf-8')

ROOT = Path(__file__).resolve().parent
ADB = Path(os.environ['LOCALAPPDATA']) / 'VoxLibris/android-experiment/sdk/platform-tools/adb.exe'
PACKAGE = 'org.voxlibris.experiment'
LOCAL = ROOT / 'evidence/local'


def adb(*args, binary=False, check=True):
    result = subprocess.run([str(ADB), '-d', *map(str, args)], capture_output=True, check=check)
    return result.stdout if binary else result.stdout.decode('utf-8', errors='replace').strip()


def device():
    model = adb('shell', 'getprop', 'ro.product.model')
    if not model.startswith('SM-S721'):
        raise RuntimeError(f'Expected a physical S24 FE (SM-S721 family), found {model!r}')
    return model


def metadata():
    device()
    props = ['ro.product.model', 'ro.product.manufacturer', 'ro.build.version.release',
             'ro.build.version.sdk', 'ro.build.version.oneui', 'ro.build.fingerprint', 'ro.product.cpu.abilist']
    return {
        'collected_at': datetime.now().astimezone().isoformat(),
        'properties': {key: adb('shell', 'getprop', key) for key in props},
        'meminfo': adb('shell', 'cat', '/proc/meminfo'),
        'battery': '\n'.join(line for line in adb('shell', 'dumpsys', 'battery').splitlines()
                             if line.strip().startswith(('AC powered:', 'USB powered:', 'Wireless powered:', 'level:', 'temperature:', 'voltage:', 'status:', 'health:'))),
        'airplane_mode': adb('shell', 'settings', 'get', 'global', 'airplane_mode_on'),
        'wifi_setting': adb('shell', 'settings', 'get', 'global', 'wifi_on'),
        'mobile_data_setting': adb('shell', 'settings', 'get', 'global', 'mobile_data'),
        'notes': 'USB-attached snapshot; settings alone do not prove absence of connectivity; no serial recorded.',
    }


def collect():
    LOCAL.mkdir(parents=True, exist_ok=True)
    stamp = datetime.now().strftime('%Y%m%d-%H%M%S')
    dest = LOCAL / stamp
    dest.mkdir()
    (dest / 'device.json').write_text(json.dumps(metadata(), ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    names = adb('shell', 'run-as', PACKAGE, 'ls', 'files/logs', check=False).splitlines()
    for name in names:
        if name.endswith('.jsonl') and '/' not in name:
            content = adb('exec-out', 'run-as', PACKAGE, 'cat', f'files/logs/{name}', binary=True)
            (dest / name).write_bytes(content)
    mem = adb('shell', 'dumpsys', 'meminfo', PACKAGE, check=False)
    (dest / 'process-memory.txt').write_text(mem, encoding='utf-8')
    pid = adb('shell', 'pidof', PACKAGE)
    if pid.isdigit():
        (dest / 'app-logcat.txt').write_text(adb('logcat', '-d', '--pid', pid, '-t', '1500'), encoding='utf-8')
    print(f'Collected local evidence: {dest}')


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('action', choices=['status', 'live', 'install', 'prepare', 'warm', 'unload', 'start', 'pause',
                                           'resume', 'restore', 'stop', 'collect', 'bench-prepare', 'bench-play'])
    parser.add_argument('--mode', choices=['short', 'reference', 'fast', 'continuity-probe', 'first-audio'], default='short')
    parser.add_argument('--voice', choices=['alex', 'santa', 'dora'], default='alex')
    parser.add_argument('--seconds', type=int, default=0)
    parser.add_argument('--minutes', type=int, default=5)
    parser.add_argument('--speed', type=float, default=0.0)
    parser.add_argument('--label', default='')
    parser.add_argument('--folder', default='')
    parser.add_argument('--loop', action='store_true')
    args = parser.parse_args()
    device()
    if args.action == 'status':
        print(json.dumps(metadata(), ensure_ascii=False, indent=2))
    elif args.action == 'live':
        names = sorted(name for name in adb('shell', 'run-as', PACKAGE, 'ls', 'files/logs').splitlines() if name.endswith('.jsonl'))
        events = [json.loads(line) for line in adb('exec-out', 'run-as', PACKAGE, 'cat', f'files/logs/{names[-1]}').splitlines() if line.strip()]
        last = lambda event: next((e for e in reversed(events) if e['event'] == event), None)
        print(json.dumps({'session': names[-1], 'first_audio': last('first_presentation_estimate'),
                          'last_sample': last('sample'), 'last_synthesis': last('synthesis'),
                          'prepare_end': last('prepare_end'), 'end': last('session_end'),
                          'underruns': sum(e.get('delta', 0) for e in events if e['event'] == 'underrun'),
                          'errors': [e for e in events if 'error' in e['event']]}, ensure_ascii=False, indent=2))
    elif args.action == 'install':
        apk = ROOT / 'app/build/outputs/apk/debug/app-debug.apk'
        print('APK SHA-256:', hashlib.file_digest(apk.open('rb'), 'sha256').hexdigest())
        print(adb('install', '-r', apk))
        print(adb('shell', 'pm', 'grant', PACKAGE, 'android.permission.POST_NOTIFICATIONS', check=False))
    elif args.action == 'collect':
        collect()
    else:
        action = {'bench-prepare': 'prepare-bench', 'bench-play': 'play-prepared'}.get(args.action, args.action)
        # Single-top retains the panel. The service is private; only this activity handles the command.
        command = ['shell', 'am', 'start', '-W', '-f', '0x20000000', '-n', f'{PACKAGE}/.MainActivity',
                   '--es', 'experiment_action', action, '--es', 'mode', args.mode,
                   '--ei', 'voice_index', str(['alex', 'santa', 'dora'].index(args.voice))]
        if args.seconds:
            command += ['--ei', 'limit_seconds', str(args.seconds)]
        if args.action == 'bench-prepare':
            command += ['--ei', 'prepare_minutes', str(args.minutes), '--es', 'prepare_label', args.label or f'{args.minutes}min']
            if args.speed:
                command += ['--ef', 'prepare_speed', str(args.speed)]
        if args.action == 'bench-play':
            command += ['--es', 'prepared_folder', args.folder or '5min']
            if args.speed:
                command += ['--ef', 'prepared_speed', str(args.speed)]
            if args.loop:
                command += ['--ez', 'prepared_loop', 'true']
        print(adb(*command))


if __name__ == '__main__':
    main()
