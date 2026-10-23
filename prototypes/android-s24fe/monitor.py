"""Bounded USB observation of one existing session; preserves raw app logs locally."""
import argparse
from datetime import datetime
import json
from pathlib import Path
import sys
import time
from device import adb, device, metadata, ROOT, PACKAGE

sys.stdout.reconfigure(encoding='utf-8')


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--max-seconds', type=int, default=2100)
    parser.add_argument('--sleep-screen', action='store_true')
    args = parser.parse_args()
    device()
    logs = sorted(name for name in adb('shell', 'run-as', PACKAGE, 'ls', 'files/logs').splitlines() if name.endswith('.jsonl'))
    name = logs[-1]
    folder = ROOT / 'evidence/local' / ('monitor-' + datetime.now().strftime('%Y%m%d-%H%M%S'))
    folder.mkdir(parents=True)
    (folder / 'device-start.json').write_text(json.dumps(metadata(), ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    print(json.dumps({'monitoring_session': name, 'local_directory': str(folder)}, ensure_ascii=False), flush=True)
    started = time.monotonic()
    last_print = 0
    screen_requested = False
    stop_requested = False
    while time.monotonic() - started < args.max_seconds:
        raw = adb('exec-out', 'run-as', PACKAGE, 'cat', f'files/logs/{name}', binary=True)
        (folder / name).write_bytes(raw)
        events = []
        for line in raw.decode('utf-8').splitlines():
            try:
                events.append(json.loads(line))
            except json.JSONDecodeError:
                pass  # A concurrent append may leave the last line incomplete; next read replaces it.
        last = lambda kind: next((e for e in reversed(events) if e['event'] == kind), {})
        sample = last('sample')
        first = last('first_presentation_estimate')
        start = last('session_start')
        end = last('session_end')
        if first and args.sleep_screen and not screen_requested:
            adb('shell', 'input', 'keyevent', '223')  # KEYCODE_SLEEP never toggles an already sleeping screen on.
            screen_requested = True
            (folder / 'screen-action.json').write_text(json.dumps({'action': 'KEYCODE_SLEEP', 'after_first_audio': True,
                'host_time': datetime.now().astimezone().isoformat()}), encoding='utf-8')
        if sample and 0 <= sample['battery_level'] <= 5 and not end and not stop_requested:
            adb('shell', 'am', 'start', '-W', '-f', '0x20000000', '-n', f'{PACKAGE}/.MainActivity', '--es', 'experiment_action', 'stop')
            stop_requested = True
            (folder / 'operator-stop.json').write_text(json.dumps({'reason': 'battery_at_or_below_5_percent',
                'battery_level': sample['battery_level']}), encoding='utf-8')
        if end or time.monotonic() - last_print >= 20:
            progress = {'session': name, 'played_seconds': round(sample.get('played_frames', 0) / 24000 / start.get('playback_speed', 1), 1),
                'pss_mib': round(sample.get('pss_kb', 0) / 1024, 1),
                'peak_pss_mib': round(max((e.get('pss_kb', 0) for e in events if e['event'] == 'sample'), default=0) / 1024, 1),
                'queue_chunks': sample.get('queued_chunks'), 'screen_on': sample.get('screen_interactive'),
                'battery_percent': sample.get('battery_level'), 'temperature_c': sample.get('battery_temperature_tenths_c', 0) / 10,
                'underrun_events': sum(e.get('delta', 0) for e in events if e['event'] == 'underrun'),
                'errors': len([e for e in events if 'error' in e['event']]), 'end': end or None}
            print(json.dumps(progress, ensure_ascii=False), flush=True)
            last_print = time.monotonic()
        if end:
            # Let an in-flight native generation return before taking the definitive snapshot.
            time.sleep(5)
            (folder / name).write_bytes(adb('exec-out', 'run-as', PACKAGE, 'cat', f'files/logs/{name}', binary=True))
            (folder / 'device-end.json').write_text(json.dumps(metadata(), ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
            print('SESSION ENDED: ' + str(folder), flush=True)
            return
        time.sleep(10)
    raise SystemExit('Observation time limit reached; no completion inferred. Session is left in its current state.')


if __name__ == '__main__':
    main()
