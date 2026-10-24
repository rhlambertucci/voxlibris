"""Orquestrador da bancada física no S24 FE. Protótipo descartável; sem código de produção.

Cada comando coleta os JSONL do próprio aparelho e grava uma cópia em evidence/bench/raw.
Uso:
    python bench.py install
    python bench.py first-audio --reps 3
    python bench.py prepare --minutes 5 --label 5min
    python bench.py prepare --minutes 30 --label 30min
    python bench.py playback --folder 30min --speed 2.0 --seconds 1800 --loop
    python bench.py report
"""
import argparse
import json
import statistics
import sys
import time
from datetime import datetime
from pathlib import Path

sys.stdout.reconfigure(encoding='utf-8')

import device

ROOT = Path(__file__).resolve().parent
EVIDENCE = ROOT / 'evidence' / 'bench'
RUN_FILE = EVIDENCE / 'runs.json'
TERMINAL = {'session_end', 'prepare_end'}


def logs():
    listing = device.adb('shell', 'run-as', device.PACKAGE, 'ls', 'files/logs', check=False)
    return sorted(name.strip() for name in listing.splitlines() if name.strip().endswith('.jsonl'))


def read_log(name):
    payload = device.adb('exec-out', 'run-as', device.PACKAGE, 'cat', f'files/logs/{name}', binary=True)
    return [json.loads(line) for line in payload.decode('utf-8', errors='replace').splitlines() if line.strip()]


def fire(action, mode=None, strings=None, ints=None, floats=None, bools=None):
    command = ['shell', 'am', 'start', '-W', '-f', '0x20000000', '-n',
               f'{device.PACKAGE}/.MainActivity', '--es', 'experiment_action', action,
               '--ei', 'voice_index', '0']
    if mode:
        command += ['--es', 'mode', mode]
    for key, value in (strings or {}).items():
        command += ['--es', key, str(value)]
    for key, value in (ints or {}).items():
        command += ['--ei', key, str(value)]
    for key, value in (floats or {}).items():
        command += ['--ef', key, str(value)]
    for key, value in (bools or {}).items():
        command += ['--ez', key, 'true' if value else 'false']
    before = set(logs())
    device.adb(*command)
    return before


def launch(action, timeout=3600, mode=None, strings=None, ints=None, floats=None, bools=None):
    before = fire(action, mode=mode, strings=strings, ints=ints, floats=floats, bools=bools)
    return wait_for_session(before, timeout)


def wait_for_session(before, timeout):
    deadline = time.time() + timeout
    while time.time() < deadline:
        time.sleep(3)
        fresh = [name for name in logs() if name not in before]
        if not fresh:
            continue
        candidate = fresh[-1]
        # Playback emits many buffer-backpressure events. Poll only the tail so
        # observation does not repeatedly transfer a growing log over USB.
        payload = device.adb('exec-out', 'run-as', device.PACKAGE, 'tail', '-n', '20',
                             f'files/logs/{candidate}')
        events = [json.loads(line) for line in payload.splitlines() if line.strip()]
        if any(event['event'] in TERMINAL for event in events) or any('error' in event['event'] for event in events):
            return candidate, read_log(candidate)
    raise RuntimeError('Sessão sem evento final; verifique o aparelho.')


def persist(kind, events, extra=None, prefix=''):
    stamp = datetime.now().strftime('%Y%m%d-%H%M%S')
    target = EVIDENCE / 'raw' / f'{stamp}-{prefix}{kind}.jsonl'
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text('\n'.join(json.dumps(e, ensure_ascii=False) for e in events) + '\n', encoding='utf-8')
    runs = json.loads(RUN_FILE.read_text(encoding='utf-8')) if RUN_FILE.exists() else []
    runs.append({
        'kind': kind,
        'at': datetime.now().astimezone().isoformat(),
        'log': str(target.relative_to(EVIDENCE)),
        'summary': summarise(events),
        'extra': extra or {},
        'events': len(events),
    })
    RUN_FILE.write_text(json.dumps(runs, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    return runs[-1]


def summarise(events):
    def pick(kind):
        return [e for e in events if e['event'] == kind]

    synthesis = [e for e in pick('prepare_synthesis') if e.get('rtf')]
    samples = pick('prepare_sample') + pick('sample')
    end = (pick('prepare_end') or pick('session_end') or [None])[-1]
    rtf = sorted(e['rtf'] for e in synthesis)
    return {
        'synthesis_chunks': len(synthesis),
        'rtf_median': round(statistics.median(rtf), 3) if rtf else None,
        'rtf_p95': round(rtf[int(0.95 * (len(rtf) - 1))], 3) if rtf else None,
        'rtf_max': round(max(rtf), 3) if rtf else None,
        'pss_peak_kb': max((e.get('pss_kb', 0) for e in samples), default=None),
        'end': end,
    }


def install(_args):
    device.device()
    device.adb('install', '-r', ROOT / 'app/build/outputs/apk/debug/app-debug.apk')
    device.adb('shell', 'pm', 'grant', device.PACKAGE, 'android.permission.POST_NOTIFICATIONS', check=False)
    print('Instalado. Rode o botão "Preparar arquivos locais" uma vez no aparelho se for a primeira vez.')


def first_audio(args):
    device.device()
    runs = []
    for index in range(args.reps):
        device.adb('shell', 'am', 'force-stop', device.PACKAGE)
        time.sleep(4)
        _, events = launch('start', timeout=600, mode='first-audio')
        start = next((e for e in events if e['event'] == 'session_start'), None)
        first = next((e for e in events if e['event'] == 'first_presentation_estimate'), None)
        run = persist('first-audio-cold', events, {
            'first_presentation_ms': first.get('ms') if first else None,
            'engine_loaded_at_command': start.get('engine_loaded_at_command') if start else None,
        }, prefix=f'{index + 1}-')
        runs.append(run)
        print(f'frio {index + 1}/{args.reps}: {run["extra"]["first_presentation_ms"]} ms')
    for index in range(args.reps):
        fire('warm')
        time.sleep(6)
        _, events = launch('start', timeout=600, mode='first-audio')
        start = next((e for e in events if e['event'] == 'session_start'), None)
        first = next((e for e in events if e['event'] == 'first_presentation_estimate'), None)
        run = persist('first-audio-hot', events, {
            'first_presentation_ms': first.get('ms') if first else None,
            'engine_loaded_at_command': start.get('engine_loaded_at_command') if start else None,
        }, prefix=f'{index + 1}-')
        runs.append(run)
        print(f'quente {index + 1}/{args.reps}: {run["extra"]["first_presentation_ms"]} ms')
    return runs


def fresh_process():
    """Mata a atividade antes de enviar um novo comando.

    Sem isso o `am start` com FLAG_ACTIVITY_SINGLE_TOP entrega o comando a uma
    instância já viva, que reexecuta o intent antigo em vez do novo.
    """
    device.adb('shell', 'am', 'force-stop', device.PACKAGE)
    time.sleep(4)


def require(events, kind, action, **fields):
    match = next((event for event in events
                  if event['event'] == action
                  and all(event.get(key) == value for key, value in fields.items())), None)
    if match is None:
        session = next((event.get('session') for event in events), None)
        raise SystemExit(f'sessão devolvida não é de {kind} (sessão {session}); '
                         'o aparelho rodou outro comando')


def prepare(args):
    device.device()
    timeout = args.minutes * 60 / 0.3 + 900
    fresh_process()
    _, events = launch('prepare-bench', timeout=timeout,
                       ints={'prepare_minutes': args.minutes},
                       floats={'prepare_speed': args.speed},
                       strings={'prepare_label': args.label})
    require(events, 'preparo', 'prepare_start')
    run = persist('prepare', events, {'minutes': args.minutes, 'label': args.label, 'speed': args.speed})
    end = run['summary']['end'] or {}
    print(f"preparo {args.label}: {end.get('audio_seconds', 0) / 60:.1f} min de áudio, "
          f"RTF mediana {run['summary']['rtf_median']}, parede {end.get('wall_ms', 0) / 1000:.0f} s, "
          f"PSS pico {end.get('sampled_peak_pss_kb', 0) / 1024:.0f} MiB → "
          f"{end.get('pss_after_release_kb', 0) / 1024:.0f} MiB após liberar")
    return run


def playback(args):
    device.device()
    fresh_process()
    _, events = launch('play-prepared', timeout=args.seconds + 900,
                       strings={'prepared_folder': args.folder},
                       floats={'prepared_speed': args.speed},
                       bools={'prepared_loop': args.loop},
                       ints={'limit_seconds': args.seconds})
    require(events, 'reprodução', 'session_start', mode='prepared')
    run = persist('playback', events, {'folder': args.folder, 'speed': args.speed, 'seconds': args.seconds})
    end = run['summary']['end'] or {}
    print(f"reprodução {args.folder} a {args.speed}×: "
          f"{end.get('listened_seconds_estimate', 0) / 60:.1f} min ouvidos, "
          f"faltas {end.get('underrun_events_observed')}, "
          f"motor na RAM no fim: {end.get('engine_loaded_at_end')}")
    return run


def report(_args):
    runs = json.loads(RUN_FILE.read_text(encoding='utf-8')) if RUN_FILE.exists() else []
    info = device.metadata()
    payload = {'generated_at': datetime.now().astimezone().isoformat(), 'device': info, 'runs': runs}
    (EVIDENCE / 'bench-results.json').write_text(json.dumps(payload, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')

    def median(values):
        clean = [v for v in values if isinstance(v, (int, float))]
        return round(statistics.median(clean), 1) if clean else None

    cold = [r['extra'].get('first_presentation_ms') for r in runs if r['kind'] == 'first-audio-cold']
    hot = [r['extra'].get('first_presentation_ms') for r in runs if r['kind'] == 'first-audio-hot']
    lines = ['# Bancada física — Galaxy S24 FE', '',
             f'Gerado em {payload["generated_at"]}.', '',
             f'- Modelo: {info["properties"].get("ro.product.model")}',
             f'- Android: {info["properties"].get("ro.build.version.release")} '
             f'(SDK {info["properties"].get("ro.build.version.sdk")})', '',
             '## Primeiro áudio, sentença curta de 15–20 palavras', '',
             f'- Frio (motor descarregado): mediana {median(cold)} ms em {len(cold)} tentativas',
             f'- Quente (motor carregado): mediana {median(hot)} ms em {len(hot)} tentativas', '',
             '## Preparação', '',
             '| Rótulo | Áudio preparado | Parede | RTF total | RTF mediana | RTF máx | PSS pico | PSS após liberar |',
             '|---|---|---|---|---|---|---|---|']
    for run in runs:
        if run['kind'] != 'prepare':
            continue
        end = run['summary']['end'] or {}
        lines.append(f'| {run["extra"]["label"]} | {end.get("audio_seconds", 0) / 60:.1f} min | '
                     f'{end.get("wall_ms", 0) / 1000:.0f} s | {end.get("rtf", 0):.3f} | {run["summary"]["rtf_median"]} | '
                     f'{run["summary"]["rtf_max"]} | {end.get("sampled_peak_pss_kb", 0) / 1024:.0f} MiB | '
                     f'{end.get("pss_after_release_kb", 0) / 1024:.0f} MiB |')
    for run in runs:
        if run['extra'].get('notes'):
            lines += ['', f'- Observação ({run["kind"]}, {run["extra"].get("label", run["extra"].get("folder", ""))}): {run["extra"]["notes"]}']
    lines += ['', '## Reprodução do áudio preparado', '']
    for run in runs:
        if run['kind'] != 'playback':
            continue
        end = run['summary']['end'] or {}
        lines.append(f'- {run["extra"]["folder"]} a {run["extra"]["speed"]}×: '
                     f'{end.get("listened_seconds_estimate", 0) / 60:.1f} min, '
                     f'{end.get("underrun_events_observed")} faltas, '
                     f'{end.get("starvation_observed_ms", 0):.0f} ms de contrapressão (buffer cheio), '
                     f'PSS pico {end.get("sampled_peak_pss_kb", 0) / 1024:.0f} MiB, '
                     f'motor na RAM no fim: {"sim" if end.get("engine_loaded_at_end") else "não"}')
    lines += ['', '## Limites da interpretação', '',
              '- USB conectado: percentual de bateria não mede energia total nem autonomia.',
              '- Preparação usa speed nominal 1,15 do Kokoro; isso não equivale a 1,15× real calibrado.',
              '- O rótulo chapter corresponde a uma meta de 10 minutos sobre o corpus cíclico, não a um capítulo completo.',
              '- Reprodução usa 2,0× sobre o arquivo preparado. A velocidade relativa à síntese 1,0× depende da velocidade real desse arquivo.',
              '- O orquestrador reinicia o processo antes da reprodução. O teste demonstra reprodução sem motor; a liberação no processo de síntese é documentada separadamente pelo prepare_end.',
              '- PSS no S24 FE não comprova compatibilidade com aparelhos de 4 GB de RAM.',
              '- Frequência instantânea baixa e temperatura alta, isoladamente, não comprovam throttling.',
              '- physical_audibility_verified permanece false; aceite auditivo continua manual.']
    (EVIDENCE / 'bench-results.md').write_text('\n'.join(lines) + '\n', encoding='utf-8')
    print(f'Relatório: {EVIDENCE / "bench-results.md"}')


def main():
    parser = argparse.ArgumentParser()
    sub = parser.add_subparsers(dest='action', required=True)
    sub.add_parser('install').set_defaults(func=install)

    fa = sub.add_parser('first-audio')
    fa.add_argument('--reps', type=int, default=3)
    fa.set_defaults(func=first_audio)

    pr = sub.add_parser('prepare')
    pr.add_argument('--minutes', type=int, default=5)
    pr.add_argument('--label', default='5min')
    pr.add_argument('--speed', type=float, default=1.15)
    pr.set_defaults(func=prepare)

    pb = sub.add_parser('playback')
    pb.add_argument('--folder', default='30min')
    pb.add_argument('--speed', type=float, default=2.0)
    pb.add_argument('--seconds', type=int, default=1800)
    pb.add_argument('--loop', action='store_true')
    pb.set_defaults(func=playback)

    sub.add_parser('report').set_defaults(func=report)

    args = parser.parse_args()
    args.func(args)


if __name__ == '__main__':
    main()
