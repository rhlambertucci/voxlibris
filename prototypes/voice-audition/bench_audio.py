"""PROTÓTIPO DESCARTÁVEL. Gera as amostras das baterias A (codec) e B (velocidade).

Não mede Android. Não altera código de produção. Só produz áudio para escuta humana.

Achado que organiza a bateria B: o parâmetro `speed` do Kokoro não é calibrado. Pedir 2,0
entrega ~1,65 de velocidade real. Por isso as amostras "diretas" são calibradas por
duração até o mesmo tempo final da amostra transposta, para que a única variável audível
seja o método. O teto do motor vira uma referência rotulada, fora do bloco cego.
"""
import argparse
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import time
from pathlib import Path

sys.stdout.reconfigure(encoding="utf-8", errors="replace")

os.environ.setdefault("OMP_NUM_THREADS", "4")
import numpy as np
import onnxruntime as ort
import soundfile as sf
from kokoro_onnx import Kokoro

ROOT = Path(__file__).resolve().parent
BENCH = ROOT / "bench"
AUDIO = BENCH / "audio"
RAW = BENCH / "raw"
CACHE = Path(os.environ["LOCALAPPDATA"]) / "VoxLibris/voice-prototype/models"
CORPUS_PATH = ROOT / "long-corpus.json"
BASELINE = ROOT / "long-manifest.json"
VOICE = "pm_alex"
VOICE_NAME = "Alex"
LANG = "pt-br"
THREADS = 4
PAUSE_S = 0.25
TARGET_RMS_DBFS = -23.0
PEAK_CEILING_DBFS = -1.0
ENGINE_MIN_SPEED = 1.0
ENGINE_MAX_SPEED = 2.0

# Trechos fixos do corpus aprovado (Dom Casmurro I–III).
# A: cena de diálogo do capítulo III — narrador e personagens.
BATTERY_A_CHUNKS = list(range(29, 37))
# B: narração contínua do capítulo II — o caso dominante de uso.
BATTERY_B_CHUNKS = list(range(13, 16))
CURVE_SPEEDS = [1.0, 1.15, 1.3, 1.45, 1.6, 1.75, 2.0]

# Ordem fixa de apresentação, escondida no player até o leitor pedir a revelação.
# Não é ensaio cego clínico: o manifest guarda o mapa completo.
BATTERY_A_ORDER = [("A-1", "opus-32"), ("A-2", "pcm16"), ("A-3", "opus-48")]
BATTERY_B_ORDER = {
    "1.15": [("B-1", "direct"), ("B-2", "stretch")],
    "1.50": [("B-3", "stretch"), ("B-4", "direct")],
    "2.00": [("B-5", "stretch"), ("B-6", "stretch_max")],
}


def sha(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def run(args):
    subprocess.run([str(a) for a in args], check=True)


def probe(path):
    out = subprocess.run(
        ["ffprobe", "-v", "error", "-show_entries", "format=duration,bit_rate",
         "-show_entries", "stream=codec_name,sample_rate,channels", "-of", "json", str(path)],
        capture_output=True, text=True, check=True).stdout
    return json.loads(out)


def loudness(path):
    """Mede LUFS integrado, LRA e pico real com o scanner EBU R128 do ffmpeg."""
    out = subprocess.run(
        ["ffmpeg", "-hide_banner", "-nostats", "-i", str(path),
         "-filter_complex", "ebur128=peak=true", "-f", "null", "-"],
        capture_output=True, text=True, check=True).stderr
    block = out.split("Summary:")[-1]

    def grab(pattern):
        found = re.search(pattern, block)
        return float(found.group(1)) if found else None

    return {
        "integrated_lufs": grab(r"I:\s+(-?\d+\.?\d*)\s+LUFS"),
        "lra_lu": grab(r"LRA:\s+(-?\d+\.?\d*)\s+LU"),
        "true_peak_dbtp": grab(r"Peak:\s+(-?\d+\.?\d*)\s+dBFS"),
    }


def load_corpus():
    text = json.loads(CORPUS_PATH.read_text(encoding="utf-8"))
    baseline = json.loads(BASELINE.read_text(encoding="utf-8"))
    if sha(CORPUS_PATH) != baseline["corpus_sha256"]:
        raise RuntimeError("long-corpus.json mudou desde a audição aprovada; abortando.")
    return text, baseline


def session():
    options = ort.SessionOptions()
    options.intra_op_num_threads = THREADS
    options.inter_op_num_threads = 1
    ort_session = ort.InferenceSession(
        str(CACHE / "kokoro-v1.0.onnx"), options, providers=["CPUExecutionProvider"])
    return Kokoro.from_session(ort_session, str(CACHE / "voices-v1.0.bin"))


def render(model, corpus, chunks, speed, tag):
    """Sintetiza (ou reaproveita) cada trecho em 24 kHz float32, com pausa de 250 ms."""
    folder = RAW / f"{VOICE}-{tag}"
    folder.mkdir(parents=True, exist_ok=True)
    pieces = []
    generated = 0
    began = time.perf_counter()
    for index in chunks:
        path = folder / f"{index:03d}.wav"
        if path.exists():
            data, rate = sf.read(path, dtype="float32")
        else:
            data, rate = model.create(corpus["chunks"][index], voice=VOICE, speed=speed, lang=LANG)
            sf.write(path, data, rate, subtype="FLOAT")
            generated += 1
        if rate != 24000 or not np.all(np.isfinite(data)) or not np.any(data):
            raise RuntimeError(f"Trecho inválido: {index} a {speed:g}×")
        pieces.extend([data, np.zeros(round(rate * PAUSE_S), dtype=np.float32)])
    audio = np.concatenate(pieces)
    return audio, 24000, round(time.perf_counter() - began, 3), generated


def normalize(data, rate):
    rms = float(np.sqrt(np.mean(np.square(data, dtype=np.float64))))
    peak = float(np.max(np.abs(data)))
    gain = min(10 ** (TARGET_RMS_DBFS / 20) / rms, 10 ** (PEAK_CEILING_DBFS / 20) / peak)
    return data * gain, float(20 * np.log10(gain))


def write_wav(path, data, rate):
    path.parent.mkdir(parents=True, exist_ok=True)
    sf.write(path, data, rate, subtype="PCM_16")


def encode_opus(source, target, kbps):
    run(["ffmpeg", "-v", "error", "-y", "-i", source, "-ar", 48000, "-ac", 1,
         "-c:a", "libopus", "-b:a", f"{kbps}k", "-vbr", "on", "-compression_level", 10, target])


def stretch(source, target, factor):
    run(["ffmpeg", "-v", "error", "-y", "-i", source, "-filter:a", f"atempo={factor:.6f}",
         "-ar", 24000, "-ac", 1, "-c:a", "pcm_s16le", target])


def describe(path, extra):
    info = probe(path)
    stream = info["streams"][0]
    measured = loudness(path)
    record = {
        "file": f"audio/{path.name}",
        "bytes": path.stat().st_size,
        "sha256": sha(path),
        "codec": stream["codec_name"],
        "sample_rate": int(stream["sample_rate"]),
        "channels": int(stream["channels"]),
        "duration_s": round(float(info["format"]["duration"]), 3),
        "measured_bitrate_kbps": round(int(info["format"]["bit_rate"]) / 1000, 1),
        "integrated_lufs": measured["integrated_lufs"],
        "lra_lu": measured["lra_lu"],
        "true_peak_dbtp": measured["true_peak_dbtp"],
    }
    record.update(extra)
    return record


class Tempo:
    """Relação medida entre o parâmetro speed do motor e a velocidade real entregue."""

    def __init__(self, model, corpus, chunks):
        self.model, self.corpus, self.chunks = model, corpus, chunks
        self.points = {}
        self.base_duration = None

    def duration(self, speed):
        speed = round(min(max(speed, ENGINE_MIN_SPEED), ENGINE_MAX_SPEED), 4)
        if speed in self.points:
            return self.points[speed]
        data, rate, _, _ = render(self.model, self.corpus, self.chunks, speed, f"b{speed:.4f}")
        value = len(data) / rate
        self.points[speed] = value
        if speed == 1.0:
            self.base_duration = value
        return value

    def measure_curve(self):
        self.duration(1.0)
        for speed in CURVE_SPEEDS:
            self.duration(speed)

    def tempo(self, speed):
        return self.base_duration / self.duration(speed)

    def speed_for(self, target):
        ordered = sorted(self.points.items())
        for (s0, d0), (s1, d1) in zip(ordered, ordered[1:]):
            t0, t1 = self.base_duration / d0, self.base_duration / d1
            if t0 <= target <= t1 and t1 > t0:
                return s0 + (s1 - s0) * (target - t0) / (t1 - t0)
        return ENGINE_MAX_SPEED

    def calibrate(self, target, tolerance=0.004):
        speed = self.speed_for(target)
        for _ in range(4):
            achieved = self.tempo(speed)
            if abs(achieved - target) <= tolerance * target:
                return speed, achieved
            correction = 1.0 + 0.75 * (target / achieved - 1.0)
            speed = min(max(speed * correction, ENGINE_MIN_SPEED), ENGINE_MAX_SPEED)
            if speed in (ENGINE_MIN_SPEED, ENGINE_MAX_SPEED):
                return speed, self.tempo(speed)
        return speed, self.tempo(speed)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--skip-audio", action="store_true", help="só reconstrói o manifest e o player")
    args = parser.parse_args()
    BENCH.mkdir(parents=True, exist_ok=True)
    AUDIO.mkdir(parents=True, exist_ok=True)
    corpus, _ = load_corpus()

    manifest_path = BENCH / "manifest.json"
    previous = json.loads(manifest_path.read_text(encoding="utf-8")) if manifest_path.exists() else {}

    if not args.skip_audio:
        model = session()
        print(f"Corpus: {corpus['words']} palavras, {len(corpus['chunks'])} trechos", flush=True)

        # ---------- Bateria A: fonte única normalizada, três codificações ----------
        a_words = sum(len(corpus["chunks"][i].split()) for i in BATTERY_A_CHUNKS)
        a_audio, a_rate, a_elapsed, a_generated = render(
            model, corpus, BATTERY_A_CHUNKS, 1.15, "a1.1500")
        a_audio, a_gain = normalize(a_audio, a_rate)
        source_a = RAW / "source-battery-a.wav"
        write_wav(source_a, a_audio, a_rate)
        print(f"Bateria A: {len(a_audio)/a_rate:.1f}s, {a_words} palavras, "
              f"síntese {a_elapsed:.1f}s ({a_generated} trechos novos)", flush=True)

        battery_a = []
        for code, scheme in BATTERY_A_ORDER:
            if scheme == "pcm16":
                target = AUDIO / f"{code}.wav"
                shutil.copyfile(source_a, target)
                extra = {"scheme": "PCM 16-bit", "nominal_kbps": 384}
            else:
                kbps = 32 if scheme == "opus-32" else 48
                target = AUDIO / f"{code}.opus"
                encode_opus(source_a, target, kbps)
                extra = {"scheme": f"Opus {kbps} kbps VBR", "nominal_kbps": kbps,
                         "encoder": "libopus (ffmpeg), 48 kHz mono, VBR ligado"}
            record = describe(target, extra)
            record.update({"code": code, "battery": "A", "group": "codec",
                           "reveal_scheme": scheme,
                           "source_duration_s": round(len(a_audio) / a_rate, 3),
                           "source_gain_db": round(a_gain, 2), "words": a_words,
                           "words_per_minute": round(a_words / record["duration_s"] * 60, 1)})
            battery_a.append(record)
            print(f"{code} [{scheme}]: {record['duration_s']:.1f}s, "
                  f"{record['measured_bitrate_kbps']} kb/s, {record['integrated_lufs']} LUFS", flush=True)

        # ---------- Bateria B: calibração do motor e comparação de velocidade ----------
        b_words = sum(len(corpus["chunks"][i].split()) for i in BATTERY_B_CHUNKS)
        tempo = Tempo(model, corpus, BATTERY_B_CHUNKS)
        tempo.measure_curve()
        base_audio, rate, base_elapsed, base_generated = render(
            model, corpus, BATTERY_B_CHUNKS, 1.0, "b1.0000")
        base_audio, _ = normalize(base_audio, rate)
        base_wav = RAW / "source-battery-b-1.0.wav"
        write_wav(base_wav, base_audio, rate)
        base_duration = len(base_audio) / rate
        print(f"Base 1,0×: {base_duration:.1f}s, {b_words} palavras "
              f"({b_words / base_duration * 60:.0f} palavras/min), síntese {base_elapsed:.1f}s", flush=True)
        for speed in CURVE_SPEEDS:
            print(f"  speed {speed:>4}: {tempo.duration(speed):6.2f}s  "
                  f"→ {tempo.tempo(speed):.3f}× real", flush=True)

        max_tempo = tempo.tempo(ENGINE_MAX_SPEED)
        ceiling_audio, _, _, _ = render(model, corpus, BATTERY_B_CHUNKS, ENGINE_MAX_SPEED, "b2.0000")
        ceiling_audio, _ = normalize(ceiling_audio, rate)
        ceiling_duration = len(ceiling_audio) / rate
        ceiling_wav = RAW / "source-battery-b-teto.wav"
        write_wav(ceiling_wav, ceiling_audio, rate)
        write_wav(AUDIO / "R-1.wav", ceiling_audio, rate)
        print(f"Teto do motor: speed 2,0 → {max_tempo:.3f}× real, {ceiling_duration:.1f}s", flush=True)

        direct = {}
        for target in (1.15, 1.50):
            speed, achieved = tempo.calibrate(target)
            audio, _, elapsed, generated = render(model, corpus, BATTERY_B_CHUNKS, speed, f"b{speed:.4f}")
            audio, gain = normalize(audio, rate)
            path = RAW / f"source-battery-b-direct-{target:.2f}.wav"
            write_wav(path, audio, rate)
            direct[target] = {"speed": speed, "achieved": achieved, "path": path,
                              "gain": gain, "elapsed": elapsed, "generated": generated,
                              "duration": len(audio) / rate}
            print(f"Direta {target:.2f}×: speed {speed:.4f} → {achieved:.3f}× real, "
                  f"{len(audio)/rate:.1f}s", flush=True)

        stretched = {}
        for target in (1.15, 1.50, 2.00):
            path = RAW / f"source-battery-b-stretch-{target:.2f}.wav"
            stretch(base_wav, path, target)
            stretched[target] = path
            print(f"Transposta {target:.2f}×: 1,0× → atempo {target:.2f}", flush=True)
        from_max = RAW / "source-battery-b-stretch-teto-2.0.wav"
        factor = ceiling_duration / (base_duration / 2.0)
        stretch(ceiling_wav, from_max, factor)
        print(f"Transposta 2,00× a partir do teto: {max_tempo:.3f}× → atempo {factor:.3f}", flush=True)

        sources = {
            "1.15": {"direct": direct[1.15]["path"], "stretch": stretched[1.15]},
            "1.50": {"direct": direct[1.50]["path"], "stretch": stretched[1.50]},
            "2.00": {"stretch": stretched[2.00], "stretch_max": from_max},
        }

        battery_b = []
        for group, order in BATTERY_B_ORDER.items():
            target = float(group)
            for code, method in order:
                target_path = AUDIO / f"{code}.wav"
                data, rate_in = sf.read(sources[group][method], dtype="float32")
                if method == "direct":
                    gain_applied = 0.0
                else:
                    data, gain_applied = normalize(data, rate_in)
                write_wav(target_path, data, rate_in)
                if method == "direct":
                    extra = {
                        "method": "síntese direta do motor, calibrada por duração",
                        "engine_speed_param": round(direct[target]["speed"], 4),
                        "engine_real_tempo": round(direct[target]["achieved"], 3),
                        "time_stretch": None,
                    }
                elif method == "stretch":
                    extra = {
                        "method": "síntese 1,0× + time-stretch WSOLA",
                        "engine_speed_param": 1.0,
                        "engine_real_tempo": 1.0,
                        "time_stretch": f"ffmpeg atempo={target:g}",
                        "stretch_gain_db": round(gain_applied, 2),
                    }
                else:
                    extra = {
                        "method": "síntese no teto do motor + time-stretch WSOLA",
                        "engine_speed_param": ENGINE_MAX_SPEED,
                        "engine_real_tempo": round(max_tempo, 3),
                        "time_stretch": f"ffmpeg atempo={factor:.4f}",
                        "stretch_gain_db": round(gain_applied, 2),
                    }
                record = describe(target_path, extra)
                record.update({"code": code, "battery": "B", "group": group,
                               "real_tempo": target, "words": b_words,
                               "words_per_minute": round(b_words / record["duration_s"] * 60, 1)})
                battery_b.append(record)
                print(f"{code} [{group}× {method}]: {record['duration_s']:.1f}s, "
                      f"{record['words_per_minute']:.0f} palavras/min, {record['integrated_lufs']} LUFS",
                      flush=True)

        reference = describe(AUDIO / "R-1.wav", {
            "method": "síntese direta no máximo do motor",
            "engine_speed_param": ENGINE_MAX_SPEED,
            "engine_real_tempo": round(max_tempo, 3),
            "time_stretch": None,
        })
        reference.update({"code": "R-1", "battery": "B", "group": "referencia",
                          "real_tempo": round(max_tempo, 3), "words": b_words,
                          "words_per_minute": round(b_words / reference["duration_s"] * 60, 1)})

        manifest = {
            "created": time.strftime("%Y-%m-%dT%H:%M:%S%z"),
            "title": "Bancada de escuta — codecs e controle de velocidade",
            "purpose": ("Decidir se Opus pode substituir PCM na quota de 125–150 MB por livro "
                        "e se as velocidades altas devem vir de síntese direta ou de time-stretch."),
            "corpus": {
                "file": "long-corpus.json", "sha256": sha(CORPUS_PATH),
                "baseline_experiment": "long-manifest.json", "work": corpus["work"],
                "chapters": corpus["chapters"], "battery_a_chunks": BATTERY_A_CHUNKS,
                "battery_b_chunks": BATTERY_B_CHUNKS,
            },
            "voice": {"engine": "Kokoro ONNX", "id": VOICE, "name": VOICE_NAME, "language": LANG},
            "method": {
                "precision": "FP32", "threads": THREADS, "chunk_pause_s": PAUSE_S,
                "loudness": (f"RMS alvo {TARGET_RMS_DBFS} dBFS, teto de pico {PEAK_CEILING_DBFS} dBFS; "
                             "sem compressor ou limitador dinâmico."),
                "battery_a": ("Uma única fonte PCM normalizada em 24 kHz. As três amostras saem dela: "
                              "a referência é o próprio WAV; as duas Opus são recodificadas a 48 kHz mono "
                              "com libopus VBR, como faria o encoder do aplicativo."),
                "battery_b": ("Cada par tem o mesmo texto e a mesma duração final. Uma amostra vem do "
                              "motor, com o parâmetro `speed` calibrado até entregar a velocidade almejada; "
                              "a outra vem de síntese 1,0× acelerada por ffmpeg atempo, um WSOLA da família "
                              "do Sonic usado pelo player Android. Não é o Sonic exato: os artefatos podem "
                              "diferir, e essa é a maior limitação desta bateria."),
                "normalization": ("Bateria A: ganho único aplicado antes das três codificações. "
                                  "Bateria B: cada amostra normalizada de forma independente, para que "
                                  "a única diferença audível seja o método."),
            },
            "calibration": {
                "finding": ("O parâmetro `speed` do Kokoro não é a velocidade entregue. A curva abaixo "
                            "foi medida neste texto, neste modelo e nesta máquina; pedir 2,0 entrega "
                            f"{max_tempo:.2f}× de velocidade real."),
                "base_1_0_duration_s": round(base_duration, 3),
                "base_words_per_minute": round(b_words / base_duration * 60, 1),
                "curve": [{"speed_param": s, "duration_s": round(tempo.duration(s), 3),
                           "real_tempo": round(tempo.tempo(s), 3)} for s in CURVE_SPEEDS],
                "max_real_tempo": round(max_tempo, 3),
                "consequence": ("Não existe síntese direta a 2,0×. A 2,0× só é possível por time-stretch; "
                                "a 1,5× é possível nos dois caminhos, e a 1,15× idem."),
            },
            "player_order": {
                "A": [code for code, _ in BATTERY_A_ORDER],
                "B_1_15": [code for code, _ in BATTERY_B_ORDER["1.15"]],
                "B_1_50": [code for code, _ in BATTERY_B_ORDER["1.50"]],
                "B_2_00": [code for code, _ in BATTERY_B_ORDER["2.00"]],
                "reference": ["R-1"],
            },
            "reveal": {
                "A": {code: scheme for code, scheme in BATTERY_A_ORDER},
                "B": {code: method for order in BATTERY_B_ORDER.values() for code, method in order},
            },
            "samples": battery_a + battery_b + [reference],
            "human_verdict": "Pendente. Não preencher por inferência do agente.",
            "limitations": [
                "Não mede Android, RAM, bateria ou underruns; isso depende do teste físico no S24 FE.",
                "O time-stretch é um proxy WSOLA, não o Sonic do AudioTrack/ExoPlayer.",
                "A aprovação do Opus não garante decodificação em tempo real no aparelho.",
                "Um trecho curto não comprova conforto em audição longa.",
                "A calibração vale para este texto, este modelo e esta máquina; outro aparelho pode variar.",
            ],
            "previous": {"available": bool(previous), "created": previous.get("created")},
        }
        manifest_path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")
        print("Manifest: " + str(manifest_path), flush=True)

    build_player()


def build_player():
    manifest = json.loads((BENCH / "manifest.json").read_text(encoding="utf-8"))
    by_code = {s["code"]: s for s in manifest["samples"]}

    def card(code, note=""):
        sample = by_code[code]
        extra = f'<p class="note">{note}</p>' if note else ""
        return (f'<article class="card"><h3>{code}</h3>'
                f'<audio controls preload="none" src="{sample["file"]}"></audio>{extra}'
                f'<p class="meta">{sample["duration_s"]:.1f} s · '
                f'{sample["words_per_minute"]:.0f} palavras/min · '
                f'{sample["measured_bitrate_kbps"]:.0f} kb/s</p></article>')

    def block(title, codes, hint):
        return (f'<section><h2>{title}</h2><p class="hint">{hint}</p>'
                + "".join(card(c) for c in codes) + "</section>")

    order = manifest["player_order"]
    body = (
        block("Bateria A — codec", order["A"],
              "Três codificações do mesmo trecho. Uma é a referência sem perdas; duas são Opus. "
              "Ouça de fone, no mesmo volume, e diga se alguma trai a voz do Alex.")
        + block("1,15× — método", order["B_1_15"],
                "Mesmo texto, mesma duração. Em uma o motor sintetizou nessa velocidade; "
                "na outra o áudio nasceu em 1,0× e foi acelerado. Qual soa mais natural?")
        + block("1,50× — método", order["B_1_50"],
                "A mesma pergunta em 1,50×, uma das velocidades de entrega previstas.")
        + block("2,00× — método", order["B_2_00"],
                "Aqui as duas amostras passaram por aceleração: uma partiu de 1,0×, a outra do "
                "máximo que o motor consegue. Qual segura melhor as consoantes?")
    )
    ceiling = by_code["R-1"]
    cap = manifest["calibration"]
    reference_block = (
        '<section><h2>Referência rotulada — o teto do motor</h2>'
        f'<p class="hint">O motor não chega a 2,00×. Pedindo velocidade máxima ele entrega '
        f'{cap["max_real_tempo"]:.2f}×, e é isto que soa. Não é um concorrente do bloco acima; '
        'serve para mostrar de onde a aceleração precisa partir.</p>'
        + card("R-1", f'síntese direta no máximo · {ceiling["words_per_minute"]:.0f} palavras/min')
        + "</section>"
    )

    reveal = json.dumps(manifest["reveal"], ensure_ascii=False)
    html = f"""<!doctype html><html lang="pt-BR"><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>VoxLibris · bancada de escuta</title>
<style>
body{{margin:0;background:#faf9f6;color:#24332b;font:16px/1.65 system-ui,sans-serif}}
main{{max-width:820px;margin:auto;padding:28px 20px 44px}}
h1{{font-size:1.55rem;line-height:1.25;margin:0 0 10px}}
h2{{font-size:1.12rem;margin:0 0 4px}}
h3{{font-size:1rem;margin:0 0 8px;font-variant-numeric:tabular-nums}}
p{{max-width:72ch;margin:8px 0 14px}}
.lead{{color:#52615a}}
section{{padding:22px 0;border-bottom:1px solid #c7d0c8}}
.hint{{color:#52615a;margin-bottom:14px}}
.card{{padding:12px 0}}
audio{{width:100%;height:44px}}
.note{{color:#6b7a71;font-size:.9rem;margin:8px 0 0}}
.meta{{color:#6b7a71;font-size:.85rem;margin:6px 0 0;font-variant-numeric:tabular-nums}}
button{{font:inherit;padding:10px 16px;border:1px solid #175c48;border-radius:8px;background:#175c48;color:#fff;cursor:pointer}}
button:hover{{background:#12503f}}
#reveal{{margin-top:26px;padding:16px;border:1px dashed #8aa196;border-radius:10px;display:none;white-space:pre-wrap;font-family:ui-monospace,monospace;font-size:.9rem}}
:focus-visible{{outline:3px solid #175c48;outline-offset:3px}}
@media(prefers-color-scheme:dark){{body{{background:#171c1a;color:#edf0eb}}section{{border-color:#506058}}
.lead,.hint,.meta,.note{{color:#b7c3ba}}#reveal{{border-color:#6c8277}}button{{background:#9bddbc;color:#12211b;border-color:#9bddbc}}}}
</style>
<main>
<h1>Bancada de escuta — codecs e velocidade</h1>
<p class="lead">Dom Casmurro, capítulos I a III · voz Alex · áudio gerado neste computador.
Os códigos são opacos de propósito: a resposta só vale se você não souber o que está ouvindo.</p>
<p>Ouça cada bloco de fone, no mesmo volume, sem pular trechos. Não existe nota de corte. O que interessa é o que incomoda: chiado, voz metálica, consoantes sumindo, fôlego errado, frases atropeladas.</p>
{body}
{reference_block}
<div id="reveal"></div>
<p style="margin-top:26px"><button id="toggle" type="button">Revelar o que é cada código</button></p>
<p class="meta">Revele só depois de ouvir todos os blocos. A pasta <code>audio/</code> tem os arquivos soltos, caso o player não abra.</p>
</main>
<script>
const map = {reveal};
let shown = false;
const box = document.getElementById('reveal');
const names = {{'pcm16':'PCM 16-bit (referência)','opus-32':'Opus 32 kbps','opus-48':'Opus 48 kbps',
  'direct':'síntese direta calibrada','stretch':'síntese 1,0× + time-stretch',
  'stretch_max':'síntese no teto do motor + time-stretch'}};
document.getElementById('toggle').addEventListener('click', () => {{
  shown = !shown;
  if (shown) {{
    const lines = [];
    for (const [k, v] of Object.entries(map.A)) lines.push(k + ' = ' + (names[v] || v));
    for (const [k, v] of Object.entries(map.B)) lines.push(k + ' = ' + (names[v] || v));
    box.textContent = lines.join('\\n');
    box.style.display = 'block';
  }} else {{ box.style.display = 'none'; }}
  document.getElementById('toggle').textContent = shown ? 'Ocultar' : 'Revelar o que é cada código';
}});
document.querySelectorAll('audio').forEach(a => {{
  a.addEventListener('play', () => document.querySelectorAll('audio').forEach(b => {{ if (a !== b) b.pause(); }}));
  a.addEventListener('ratechange', () => {{ if (a.playbackRate !== 1) a.playbackRate = 1; }});
}});
</script></html>"""
    (BENCH / "index.html").write_text(html, encoding="utf-8")
    print("Player: " + str(BENCH / "index.html"), flush=True)


if __name__ == "__main__":
    main()
