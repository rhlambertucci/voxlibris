"""PROTÓTIPO DESCARTÁVEL. Gera áudio local para avaliação humana; não mede Android."""
import argparse
import base64
from concurrent.futures import ThreadPoolExecutor
import hashlib
import importlib.metadata
import json
import os
from pathlib import Path
import platform
import subprocess
import tarfile
import time
import urllib.request

os.environ.setdefault("OMP_NUM_THREADS", "4")
import numpy as np
import soundfile as sf

ROOT = Path(__file__).resolve().parent
CACHE = Path(os.environ.get("LOCALAPPDATA", str(Path.home()))) / "VoxLibris/voice-prototype/models"
CORPUS = json.loads((ROOT / "corpus.json").read_text(encoding="utf-8"))
ASSETS = {
    "kokoro-v1.0.onnx": "https://github.com/thewh1teagle/kokoro-onnx/releases/download/model-files-v1.1/kokoro-v1.0.onnx",
    "voices-v1.0.bin": "https://github.com/thewh1teagle/kokoro-onnx/releases/download/model-files-v1.1/voices-v1.0.bin",
    "vits-piper-pt_BR-cadu-medium.tar.bz2": "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-pt_BR-cadu-medium.tar.bz2",
}
# Ordem fixa, escondida visualmente até o leitor pedir a revelação; não é ensaio cego clínico.
VOICES = {"A": "pm_alex", "B": "piper_cadu", "C": "pf_dora", "D": "pm_santa"}


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def download(item):
    name, url = item
    path = CACHE / name
    if not path.exists():
        print(f"Baixando {name}", flush=True)
        partial = path.with_suffix(path.suffix + ".part")
        urllib.request.urlretrieve(url, partial)
        partial.replace(path)
    print(f"Disponível {name}: {path.stat().st_size:,} bytes", flush=True)
    return {"name": name, "url": url, "bytes": path.stat().st_size, "sha256": digest(path)}


def prepare():
    CACHE.mkdir(parents=True, exist_ok=True)
    with ThreadPoolExecutor(max_workers=3) as pool:
        assets = list(pool.map(download, ASSETS.items()))
    cadu = CACHE / "vits-piper-pt_BR-cadu-medium"
    if not cadu.exists():
        with tarfile.open(CACHE / "vits-piper-pt_BR-cadu-medium.tar.bz2") as archive:
            archive.extractall(CACHE, filter="data")
    return assets, cadu


def generate():
    assets, cadu = prepare()
    import onnxruntime as ort
    from kokoro_onnx import Kokoro
    import sherpa_onnx
    options = ort.SessionOptions()
    options.intra_op_num_threads = 4
    options.inter_op_num_threads = 1
    session = ort.InferenceSession(str(CACHE / "kokoro-v1.0.onnx"), options, providers=["CPUExecutionProvider"])
    kokoro = Kokoro.from_session(session, str(CACHE / "voices-v1.0.bin"))
    print("Vozes pt-BR:", [v for v in kokoro.get_voices() if v.startswith(("pf_", "pm_"))], flush=True)
    config = sherpa_onnx.OfflineTtsConfig(model=sherpa_onnx.OfflineTtsModelConfig(
        vits=sherpa_onnx.OfflineTtsVitsModelConfig(
            model=str(cadu / "pt_BR-cadu-medium.onnx"), tokens=str(cadu / "tokens.txt"),
            data_dir=str(cadu / "espeak-ng-data")), num_threads=4))
    if not config.validate():
        raise RuntimeError("Configuração Cadu inválida")
    piper = sherpa_onnx.OfflineTts(config)
    for folder in ("audio", "raw"):
        (ROOT / folder).mkdir(exist_ok=True)
    manifest_path = ROOT / "manifest.json"
    manifest = {
        "created": time.strftime("%Y-%m-%dT%H:%M:%S%z"), "machine": platform.platform(),
        "packages": {p: importlib.metadata.version(p) for p in ("kokoro-onnx", "onnxruntime", "sherpa-onnx", "soundfile", "numpy", "espeakng-loader")},
        "voices": VOICES, "assets": assets, "corpus_sha256": digest(ROOT / "corpus.json"),
        "frontend": {"kokoro": "eSpeak NG pt-br via kokoro-onnx", "piper": "eSpeak NG do pacote sherpa pt_BR-cadu-medium"},
        "method": "CPU, 4 threads; FP32. Trechos fixos; pausa adicional 250 ms. Ganho uniforme por arquivo para RMS -23 dBFS limitado por pico -1 dBFS; sem compressor. WAV mono e MP3 96 kb/s em 24 kHz. Player 1x.",
        "samples": [], "human_verdict": "Pendente; não preencher por inferência do agente.",
        "limitations": "Sem medição Android, RAM móvel ou bateria; sem aprovação de fadiga longa. Velocidades nominais não igualam palavras/minuto entre motores. Só quatro candidatos iniciais; não exclui os demais."
    }
    previous = json.loads(manifest_path.read_text(encoding="utf-8"))["samples"] if manifest_path.exists() else []
    for label, voice in VOICES.items():
        for passage in CORPUS:
            speeds = [1.0, 0.9, 1.15] if passage["id"] == "narracao" else [1.0]
            for speed in speeds:
                key = f'{label}-{passage["id"]}-{speed:g}'
                raw_path = ROOT / "raw" / f"{key}.wav"
                wav_path = ROOT / "audio" / f"{key}.wav"
                mp3_path = ROOT / "audio" / f"{key}.mp3"
                old = next((s for s in previous if s["id"] == key), None)
                if old and mp3_path.exists() and wav_path.exists():
                    manifest["samples"].append(old)
                    continue
                chunks = []
                start = time.perf_counter()
                for segment_index, segment in enumerate(passage["segments"], 1):
                    print(f"Gerando {key}, trecho {segment_index}/3", flush=True)
                    if voice == "piper_cadu":
                        generated = piper.generate(text=segment, sid=0, speed=speed)
                        data, rate = generated.samples, generated.sample_rate
                    else:
                        data, rate = kokoro.create(segment, voice=voice, speed=speed, lang="pt-br")
                    chunks.extend([data, np.zeros(round(rate * 0.25), dtype=np.float32)])
                elapsed = time.perf_counter() - start
                data = np.concatenate(chunks)
                if not np.all(np.isfinite(data)) or not np.any(data):
                    raise RuntimeError(f"Áudio inválido: {key}")
                sf.write(raw_path, data, rate, subtype="FLOAT")
                rms = float(np.sqrt(np.mean(np.square(data, dtype=np.float64))))
                peak = float(np.max(np.abs(data)))
                gain = min(10 ** (-23 / 20) / rms, 10 ** (-1 / 20) / peak)
                normalized = raw_path.with_suffix(".normalized.wav")
                sf.write(normalized, data * gain, rate, subtype="PCM_16")
                subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", str(normalized), "-ar", "24000", str(wav_path)], check=True)
                subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", str(wav_path), "-b:a", "96k", str(mp3_path)], check=True)
                duration = len(data) / rate
                words = len(" ".join(passage["segments"]).split())
                sample = {"id": key, "label": label, "voice": voice, "passage": passage["id"], "speed": speed,
                          "duration_s": round(duration, 3), "generation_s": round(elapsed, 3), "words_per_minute": round(words / duration * 60, 1),
                          "gain_db": round(20 * np.log10(gain), 2), "mp3": f"audio/{mp3_path.name}", "wav": f"audio/{wav_path.name}",
                          "mp3_sha256": digest(mp3_path), "wav_sha256": digest(wav_path)}
                manifest["samples"].append(sample)
                manifest_path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")
                print(f"{key}: {duration:.1f}s, geração {elapsed:.1f}s, {sample['words_per_minute']} palavras/min", flush=True)
    manifest_path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")


def build():
    manifest = json.loads((ROOT / "manifest.json").read_text(encoding="utf-8"))
    # Prévias para a conversa; truncadas e comprimidas, não substituem os trechos completos.
    for label in VOICES:
        wav = ROOT / "audio" / f"{label}-narracao-1.wav"
        if wav.exists():
            subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", str(wav), "-t", "9",
                            "-af", "afade=t=out:st=8.92:d=0.08", "-b:a", "64k",
                            str(ROOT / "audio" / f"{label}-preview.mp3")], check=True)
    for sample in manifest["samples"]:
        payload = base64.b64encode((ROOT / sample["mp3"]).read_bytes()).decode("ascii")
        sample["src"] = "data:audio/mpeg;base64," + payload
    template = (ROOT / "player.template.html").read_text(encoding="utf-8")
    payload = json.dumps({"manifest": manifest, "corpus": CORPUS}, ensure_ascii=False).replace("</", "<\\/")
    (ROOT / "index.html").write_text(template.replace("/*DATA*/", payload), encoding="utf-8")
    print("Player independente: " + str(ROOT / "index.html"), flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--build-only", action="store_true")
    args = parser.parse_args()
    if not args.build_only:
        generate()
    build()
