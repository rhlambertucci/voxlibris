"""PROTÓTIPO DESCARTÁVEL: audição contínua de Kokoro no computador em síntese 1,15."""
import base64
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET
import zipfile

os.environ.setdefault("OMP_NUM_THREADS", "4")
import numpy as np
import onnxruntime as ort
import soundfile as sf
from kokoro_onnx import Kokoro

ROOT = Path(__file__).resolve().parent
BOOK = ROOT.parents[1] / "Livros/dom-casmurro.epub"
CACHE = Path(os.environ["LOCALAPPDATA"]) / "VoxLibris/voice-prototype/models"
VOICES = {"A": ("Alex · principal", "pm_alex"), "D": ("Santa · secundária", "pm_santa"), "C": ("Dora · alternativa feminina", "pf_dora")}


def sha(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def corpus():
    paragraphs = []
    chapter = 0
    with zipfile.ZipFile(BOOK) as archive:
        tree = ET.fromstring(archive.read("OEBPS/Dom_Casmurro_Miolo-5.xhtml"))
        for element in tree.iter():
            if element.tag.split("}")[-1] not in ("p", "h1", "h2", "h3"):
                continue
            text = " ".join("".join(element.itertext()).split())
            if not text:
                continue
            if text.startswith("CAPÍTULO"):
                chapter += 1
                if chapter > 3:
                    break
                parts = [" ".join(p.split()) for p in element.itertext() if p.strip()]
                assert len(parts) == 2
                number = ["um", "dois", "três"][chapter - 1]
                text = f"Capítulo {number}. {parts[1]}"
                if text[-1] not in ".!?":
                    text += "."
            if chapter:
                paragraphs.append(text)
    assert chapter == 4 and len(paragraphs) > 20
    chunks = []
    for paragraph in paragraphs:
        remainder = paragraph
        while len(remainder) > 350:
            candidates = [m.end() for m in re.finditer(r"[.!?;:,](?=\s)", remainder[:350]) if m.end() >= 160]
            cut = candidates[-1] if candidates else remainder.rfind(" ", 0, 350)
            assert cut > 0
            chunks.append(remainder[:cut].strip())
            remainder = remainder[cut:].strip()
        if remainder:
            chunks.append(remainder)
    assert " ".join(chunks) == " ".join(paragraphs)
    result = {
        "work": "Dom Casmurro", "author": "Machado de Assis", "chapters": "I–III, completos",
        "source": "EPUB local fornecido pelo leitor, edição Edições Câmara; somente texto dos capítulos, sem paratextos ou ilustrações.",
        "epub_sha256": sha(BOOK), "normalization": "Espaços normalizados; títulos com I/II/III expandidos para um/dois/três. Prosa preservada.",
        "words": len(" ".join(paragraphs).split()), "paragraphs": paragraphs, "chunks": chunks,
    }
    path = ROOT / "long-corpus.json"
    path.write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding="utf-8")
    return result, sha(path)


def main():
    text, corpus_hash = corpus()
    baseline = json.loads((ROOT / "manifest.json").read_text(encoding="utf-8"))
    for asset in baseline["assets"][:2]:
        assert sha(CACHE / asset["name"]) == asset["sha256"]
    options = ort.SessionOptions()
    options.intra_op_num_threads = 4
    options.inter_op_num_threads = 1
    session = ort.InferenceSession(str(CACHE / "kokoro-v1.0.onnx"), options, providers=["CPUExecutionProvider"])
    model = Kokoro.from_session(session, str(CACHE / "voices-v1.0.bin"))
    manifest = {
        "corpus_sha256": corpus_hash, "baseline_experiment": "manifest.json", "speed_synthesis": 1.15,
        "player_speed": 1, "language": "pt-br", "precision": "FP32", "threads": 4,
        "method": "Mesmos trechos para as três vozes, no máximo 350 caracteres, pausa adicional 250 ms por trecho. Ganho constante RMS alvo -23 dBFS, pico limitado -1 dBFS. Sem compressor. MP3 mono 96 kb/s, 24 kHz.",
        "purpose": "Audição humana de conforto inicial em leitura contínua; não é benchmark Android nem teste de fila em tempo real.",
        "human_verdict": "Pendente. Preferências dos trechos curtos não comprovam conforto prolongado.", "samples": [],
    }
    print(f"Corpus: {text['words']} palavras, {len(text['chunks'])} trechos, capítulos I–III completos", flush=True)
    for label, (name, voice) in VOICES.items():
        folder = ROOT / "raw" / f"long-{corpus_hash[:12]}-1.15-{voice}"
        folder.mkdir(parents=True, exist_ok=True)
        chunks = []
        start = time.perf_counter()
        for index, segment in enumerate(text["chunks"], 1):
            path = folder / f"{index:03d}.wav"
            if path.exists():
                data, rate = sf.read(path, dtype="float32")
            else:
                data, rate = model.create(segment, voice=voice, speed=1.15, lang="pt-br")
                sf.write(path, data, rate, subtype="FLOAT")
            assert rate == 24000 and np.all(np.isfinite(data)) and np.any(data)
            chunks.extend([data, np.zeros(round(rate * .25), dtype=np.float32)])
            if index % 5 == 0 or index == len(text["chunks"]):
                print(f"{label} {voice}: {index}/{len(text['chunks'])}", flush=True)
        generation_seconds = time.perf_counter() - start
        data = np.concatenate(chunks)
        rms = float(np.sqrt(np.mean(np.square(data, dtype=np.float64))))
        peak = float(np.max(np.abs(data)))
        gain = min(10 ** (-23 / 20) / rms, 10 ** (-1 / 20) / peak)
        wav = ROOT / "audio" / f"{label}-long-1.15.wav"
        sf.write(wav, data * gain, rate, subtype="PCM_16")
        mp3 = wav.with_suffix(".mp3")
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", str(wav), "-b:a", "96k", str(mp3)], check=True)
        subprocess.run(["ffmpeg", "-v", "error", "-i", str(mp3), "-f", "null", "-"], check=True)
        decoded, checked_rate = sf.read(wav)
        assert checked_rate == 24000 and np.max(np.abs(decoded)) < 1
        sample = {"label": label, "name": name, "voice": voice, "duration_s": round(len(data) / rate, 3),
                  "generation_elapsed_s_including_cache": round(generation_seconds, 3), "gain_db": round(20 * np.log10(gain), 3),
                  "wav": f"audio/{wav.name}", "mp3": f"audio/{mp3.name}", "wav_sha256": sha(wav), "mp3_sha256": sha(mp3),
                  "generated_or_loaded_chunks": len(text["chunks"]), "mp3_decode_without_error": True}
        manifest["samples"].append(sample)
        (ROOT / "long-manifest.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")
        print(f"Concluído {label}: {sample['duration_s']/60:.2f} minutos", flush=True)
        del data, chunks, decoded
    rows = []
    for sample in manifest["samples"]:
        payload = base64.b64encode((ROOT / sample["mp3"]).read_bytes()).decode("ascii")
        duration = f"{int(sample['duration_s']//60)}min {round(sample['duration_s']%60):02d}s"
        rows.append(f'<section><h2>{sample["label"]} — {sample["name"]}</h2><p>{duration} · síntese 1,15 · reprodução 1×</p><audio aria-label="Ouvir {sample["name"]}" controls preload="metadata" src="data:audio/mpeg;base64,{payload}"></audio></section>')
    book = "".join(f"<p>{p.replace('&','&amp;').replace('<','&lt;')}</p>" for p in text["paragraphs"])
    html = '''<!doctype html><html lang="pt-BR"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>VoxLibris · audição contínua em 1,15</title>
<style>body{margin:0;background:#faf9f6;color:#24332b;font:16px/1.65 system-ui,sans-serif}main{max-width:860px;margin:auto;padding:24px 20px 40px}h1{font-size:1.6rem;line-height:1.25;margin:0 0 16px}h2{font-size:1.15rem;margin:0}p{max-width:72ch;margin:8px 0 14px}section{padding:22px 0;border-bottom:1px solid #c7d0c8}audio{width:100%;height:44px}section p,small{color:#52615a}summary{cursor:pointer;font-weight:600;color:#175c48}details{margin-top:28px}details p{font-family:Georgia,serif;font-size:1.08rem}:focus-visible{outline:3px solid #175c48;outline-offset:3px}@media(prefers-color-scheme:dark){body{background:#171c1a;color:#edf0eb}section{border-color:#506058}section p,small{color:#b7c3ba}summary{color:#9bddbc}}@media(max-width:480px){main{padding:20px 16px 32px}h1{font-size:1.4rem}}</style>
<main><h1>Leitura contínua em 1,15</h1><p>Dom Casmurro, de Machado de Assis · capítulos I a III completos, do EPUB disponível neste computador. Mesmo texto nas três vozes. O áudio já foi sintetizado em 1,15; mantenha o player em 1×.</p><p>Comece por Alex. Observe se a voz continua agradável, se dá vontade de desacelerar e se pausas, pronúncias ou repetições incomodam. Depois compare Santa e Dora. Faça pausas entre vozes conforme precisar.</p><p><small>Áudios pré-gerados no computador. Esta audição investiga conforto inicial; não valida desempenho, bateria, memória ou leitura de uma hora no Android.</small></p>'''
    html += "".join(rows) + '<details><summary>Conferir o texto completo narrado</summary>' + book + '</details></main><script>document.querySelectorAll("audio").forEach(a=>{a.addEventListener("play",()=>{document.querySelectorAll("audio").forEach(b=>{if(a!==b)b.pause()});a.playbackRate=1});a.addEventListener("ratechange",()=>{if(a.playbackRate!==1)a.playbackRate=1})});</script></html>'
    (ROOT / "long-reading.html").write_text(html, encoding="utf-8")
    print("Player contínuo pronto: " + str(ROOT / "long-reading.html"), flush=True)


if __name__ == "__main__":
    main()
