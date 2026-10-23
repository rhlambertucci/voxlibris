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
    synth = [e for e in events if e['event'] == 'synthesis'
             and (not end or e['monotonic_ns'] <= end['monotonic_ns'])]
    post_end_synth = [e for e in events if e['event'] == 'synthesis'
                      and end and e['monotonic_ns'] > end['monotonic_ns']]
    first = next((e for e in events if e['event'] == 'first_presentation_estimate'), {})
    rtfs = [e['rtf'] for e in synth]
    all_frames = sum(round(e['audio_seconds'] * 24000) for e in synth)
    one_pass = bool(end and end.get('reason') == 'corpus_finished' and not start.get('restore'))
    first_minute = [s['pss_kb'] / 1024 for s in samples
                    if s['monotonic_ns'] - start.get('monotonic_ns', 0) <= 60e9]
    last_ns = samples[-1]['monotonic_ns'] if samples else 0
    last_minute = [s['pss_kb'] / 1024 for s in samples if last_ns - s['monotonic_ns'] <= 60e9]
    screen_off_seconds = sum((b['monotonic_ns'] - a['monotonic_ns']) / 1e9
                             for a, b in zip(samples, samples[1:])
                             if not a['screen_interactive'] and not b['screen_interactive']
                             and 0 < b['monotonic_ns'] - a['monotonic_ns'] <= 5e9)
    return {'log': path.name, 'session': start.get('session'), 'model': start.get('model'),
            'app_version': start.get('app_version'), 'producer_policy': start.get('producer_policy'),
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
            'screen_off_seconds_between_adjacent_samples': screen_off_seconds,
            'pss_first_minute_median_mib': statistics.median(first_minute) if first_minute else None,
            'pss_last_minute_median_mib': statistics.median(last_minute) if last_minute else None,
            'battery_first_sample': samples[0].get('battery_level') if samples else None,
            'battery_last_sample': samples[-1].get('battery_level') if samples else None,
            'max_battery_temperature_c': max((s.get('battery_temperature_tenths_c', 0) / 10 for s in samples), default=None),
            'synthesized_chunks': len(synth), 'rtf_median': statistics.median(rtfs) if rtfs else None,
            'synthesized_audio_seconds': sum(e['audio_seconds'] for e in synth),
            'all_generated_frames_presented_for_one_pass': (end.get('played_frames') == all_frames) if one_pass else None,
            'rtf_max': max(rtfs, default=None),
            'syntheses_returning_after_session_end': len(post_end_synth),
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
