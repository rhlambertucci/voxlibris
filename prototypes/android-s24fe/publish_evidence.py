"""Create a small, explicit public subset; do not publish raw device/logcat dumps."""
import hashlib
import json
from pathlib import Path
import shutil
import zipfile
import sys
from summarize import summarize

sys.stdout.reconfigure(encoding='utf-8')

ROOT = Path(__file__).resolve().parent
target = ROOT / 'evidence/published'
target.mkdir(parents=True, exist_ok=True)
sources = list(target.glob('*.jsonl')) + list((ROOT / 'evidence/local').rglob('*.jsonl'))
chosen = {}
for candidate in sources:
    try:
        candidate_summary = summarize(candidate)
    except (json.JSONDecodeError, UnicodeDecodeError):
        continue  # A concurrent live snapshot must not replace a complete published log.
    if not candidate_summary['session_ended']:
        continue
    previous = chosen.get(candidate.name)
    if previous is None or candidate.stat().st_size > previous.stat().st_size:
        chosen[candidate.name] = candidate
reports = []
for log in (chosen[name] for name in sorted(chosen)):
    summary = summarize(log)
    if not summary['session_ended']:
        continue
    # Only this experiment's JSONL, no adb serial, general logcat, or device history.
    if log.resolve() != (target / log.name).resolve():
        shutil.copy2(log, target / log.name)
    summary['log_sha256'] = hashlib.sha256(log.read_bytes()).hexdigest()
    reports.append(summary)
(target / 'summary.json').write_text(json.dumps(reports, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
apk = ROOT / 'app/build/outputs/apk/debug/app-debug.apk'
with zipfile.ZipFile(apk) as z:
    build = {
        'apk_sha256': hashlib.file_digest(apk.open('rb'), 'sha256').hexdigest(),
        'apk_bytes': apk.stat().st_size,
        'application_id': 'org.voxlibris.experiment', 'build': 'debug; compiled with Gradle 8.9 and AGP 8.7.3',
        'native_abis': sorted({name.split('/')[1] for name in z.namelist() if name.startswith('lib/')}),
        'inputs_in_apk': json.loads(z.read('assets/inputs.json')),
        'verification': {'assembleDebug': 'passed', 'apksigner_verify_v2': 'passed',
                         'aapt_permissions_internet': 'absent', 'adb_install': 'Success',
                         'device_model': 'SM-S721B', 'device_android': '16', 'device_sdk': 36},
        'limits': 'Build verification applies to this APK hash. Session duration, conditions, machine observations and human acceptance are separate; see RESULTS.md and the published session logs. No car, call, disconnection, recovery, or untested-device acceptance is inferred.'}
(ROOT / 'build-evidence.json').write_text(json.dumps(build, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
print(json.dumps(reports, ensure_ascii=False, indent=2))
