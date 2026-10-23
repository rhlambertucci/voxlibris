"""Physical S24 FE check: saved point across process death and explicit restore."""
from datetime import datetime
import json
import time
import xml.etree.ElementTree as ET
from device import adb, device, ROOT, PACKAGE


def prefs():
    xml = adb('exec-out', 'run-as', PACKAGE, 'cat', 'shared_prefs/discardable-point.xml')
    return {e.attrib['name']: int(e.attrib['value']) if e.tag == 'int' else e.text
            for e in ET.fromstring(xml)}


def names():
    return sorted(n for n in adb('shell', 'run-as', PACKAGE, 'ls', 'files/logs').splitlines() if n.endswith('.jsonl'))


def command(action=None):
    args = ['shell', 'am', 'start', '-W', '-f', '0x20000000', '-n', f'{PACKAGE}/.MainActivity']
    if action:
        args += ['--es', 'experiment_action', action]
    adb(*args)


def main():
    device()
    folder = ROOT / 'evidence/local' / ('recovery-' + datetime.now().strftime('%Y%m%d-%H%M%S'))
    folder.mkdir(parents=True)
    command('stop')
    time.sleep(2)
    before = prefs()
    previous_logs = names()
    assert set(before) == {'mode', 'sid', 'index', 'offset'}, before
    old_pid = adb('shell', 'pidof', PACKAGE, check=False)
    adb('shell', 'am', 'force-stop', PACKAGE)
    stopped = not adb('shell', 'pidof', PACKAGE, check=False)
    after_kill = prefs()
    command()
    time.sleep(2)
    new_pid = adb('shell', 'pidof', PACKAGE, check=False)
    no_new_session_on_open = names() == previous_logs
    after_open = prefs()
    report = {'scope': 'Physical Android process/persistence check, not an acoustic word alignment test',
              'model': device(), 'saved_before': before, 'saved_after_kill': after_kill,
              'saved_after_open': after_open, 'process_stopped_observed': stopped,
              'process_changed_observed': bool(old_pid and new_pid and old_pid != new_pid),
              'no_new_narration_session_on_open': no_new_session_on_open,
              'explicit_restore_command_sent': True}
    assert stopped and before == after_kill == after_open and no_new_session_on_open, report
    print('Saved point preserved; reopening created no narration session. Sending explicit restore.', flush=True)
    command('restore')
    deadline = time.monotonic() + 90
    current = None
    while time.monotonic() < deadline:
        added = [n for n in names() if n not in previous_logs]
        if added:
            current = added[-1]
            raw = adb('exec-out', 'run-as', PACKAGE, 'cat', f'files/logs/{current}', binary=True)
            (folder / current).write_bytes(raw)
            events = [json.loads(line) for line in raw.decode('utf-8').splitlines() if line.strip()]
            if any(e['event'] == 'first_presentation_estimate' for e in events):
                start = next(e for e in events if e['event'] == 'session_start')
                synth = next(e for e in events if e['event'] == 'synthesis')
                report.update({'restore_session': start['session'], 'restore_flag': start['restore'],
                               'first_regenerated_index': synth['index'],
                               'expected_source_offset_frames': before['offset'],
                               'expected_source_offset_seconds': before['offset'] / 24000,
                               'human_word_alignment': 'pending reader response'})
                assert start['restore'] and synth['index'] == before['index'], report
                print('Explicit restore reached audio at the saved corpus segment. Listening window: 10 seconds.', flush=True)
                time.sleep(10)
                break
        time.sleep(2)
    else:
        report['failure'] = 'No first audio observed within 90 seconds'
    command('pause')
    time.sleep(1)
    report['saved_after_listening'] = prefs()
    command('stop')
    time.sleep(2)
    if current:
        (folder / current).write_bytes(adb('exec-out', 'run-as', PACKAGE, 'cat', f'files/logs/{current}', binary=True))
    (folder / 'recovery-report.json').write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    print(json.dumps(report, ensure_ascii=False, indent=2), flush=True)
    print('LOCAL EVIDENCE: ' + str(folder), flush=True)


if __name__ == '__main__':
    main()
