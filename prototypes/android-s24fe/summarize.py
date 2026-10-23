"""Summarize actual logs without converting untested criteria into approvals."""
import argparse
import json
from pathlib import Path
import statistics
import sys

sys.stdout.reconfigure(encoding='utf-8')


def summarize(path):
    events = [json.loads(line) for line in path.read_text(encoding='utf-8').splitlines() if line.strip()]
    start = next((e for e in events if e['event'] == 'session_start'), {})
    end = next((e for e in reversed(events) if e['event'] == 'session_end'), None)
    samples = [e for e in events if e['event'] == 'sample']
    synth = [e for e in events if e['event'] == 'synthesis']
    first = next((e for e in events if e['event'] == 'first_presentation_estimate'), {})
    rtfs = [e['rtf'] for e in synth]
    return {'log': path.name, 'session': start.get('session'), 'model': start.get('model'),
            'mode': start.get('mode'), 'voice': start.get('voice'),
            'engine_loaded_at_command': start.get('engine_loaded_at_command'),
            'session_ended': end is not None, 'end': end,
            'requested_duration_seconds': start.get('limit_seconds'),
            'duration_reached_in_log': bool(end and end.get('reason') == 'duration_reached'),
            'first_presentation_estimate': first or None,
            'sampled_peak_pss_mib': max((s['pss_kb'] / 1024 for s in samples), default=None),
            'sampled_peak_rss_mib': max((s['rss_kb'] / 1024 for s in samples), default=None),
            'max_queued_chunks': max((s['queued_chunks'] for s in samples), default=None),
            'max_queued_seconds': max((s['queued_seconds'] for s in samples), default=None),
            'screen_off_samples': sum(not s['screen_interactive'] for s in samples),
            'synthesized_chunks': len(synth), 'rtf_median': statistics.median(rtfs) if rtfs else None,
            'rtf_max': max(rtfs, default=None),
            'supply_underrun_events': [e for e in events if e['event'] == 'underrun'],
            'interruptions': [e for e in events if e['event'] in ['paused', 'resumed', 'audio_route']],
            'errors': [e for e in events if 'error' in e['event']],
            'human_audibility_naturalness_offline_car_acceptance': 'not inferred from machine logs'}


if __name__ == '__main__':
    p = argparse.ArgumentParser()
    p.add_argument('path', type=Path)
    args = p.parse_args()
    paths = [args.path] if args.path.is_file() else sorted(args.path.glob('*.jsonl'))
    print(json.dumps([summarize(path) for path in paths], ensure_ascii=False, indent=2))
