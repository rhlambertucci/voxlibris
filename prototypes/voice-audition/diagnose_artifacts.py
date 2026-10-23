"""PROTÓTIPO HITL: originais confirmados pelo leitor e variações controladas de Alex.

Loop: python prototypes/voice-audition/diagnose_artifacts.py; ouvir artifact-comparison.html.
O parecer de naturalidade é humano; verificações de arquivo não constituem aprovação.
"""
import base64
import hashlib
import json
import os
from pathlib import Path
import subprocess

os.environ.setdefault("OMP_NUM_THREADS", "4")
import numpy as np
import onnxruntime as ort
import soundfile as sf
from kokoro_onnx import Kokoro

ROOT = Path(__file__).resolve().parent
CACHE = Path(os.environ["LOCALAPPDATA"]) / "VoxLibris/voice-prototype/models"


def sha(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def main():
    corpus = json.loads((ROOT / "long-corpus.json").read_text(encoding="utf-8"))
    manifest = json.loads((ROOT / "long-manifest.json").read_text(encoding="utf-8"))
    sample = next(s for s in manifest["samples"] if s["label"] == "A")
    source = ROOT / sample["wav"]
    assert sha(source) == sample["wav_sha256"]
    assert sha(ROOT / "long-corpus.json") == manifest["corpus_sha256"]
    baseline_assets = json.loads((ROOT / "manifest.json").read_text(encoding="utf-8"))["assets"][:2]
    for asset in baseline_assets:
        assert sha(CACHE / asset["name"]) == asset["sha256"]
    original, rate = sf.read(source, dtype="float32")
    assert rate == 24000
    chunks_folder = ROOT / "raw" / f"long-{manifest['corpus_sha256'][:12]}-1.15-pm_alex"
    boundaries = []
    cursor = 0
    for index, text in enumerate(corpus["chunks"], 1):
        info = sf.info(chunks_folder / f"{index:03d}.wav")
        assert info.samplerate == rate
        end = cursor + info.frames
        boundaries.append({"chunk": index, "start_frame": cursor, "audio_end_frame": end,
                           "end_frame": end + round(rate * .25), "text": text})
        cursor = end + round(rate * .25)
    assert cursor == len(original)
    cases = [
        {"id": "que", "title": "Perto de 20 s · frase interrompida após que", "indices": [1, 2], "reported_seconds": [20]},
        {"id": "bonitos", "title": "31–33 s · São muito bonitos", "indices": [3, 4, 5], "reported_seconds": [31, 33]},
    ]
    config = ort.SessionOptions()
    config.intra_op_num_threads = 4
    config.inter_op_num_threads = 1
    session = ort.InferenceSession(str(CACHE / "kokoro-v1.0.onnx"), config, providers=["CPUExecutionProvider"])
    model = Kokoro.from_session(session, str(CACHE / "voices-v1.0.bin"))
    evidence = {"source_wav_sha256": sample["wav_sha256"], "source_corpus_sha256": manifest["corpus_sha256"],
                "voice": "pm_alex", "precision": "FP32", "frontend": "pt-br", "threads": 4,
                "feedback_loop": "HITL: usuário já identificou defeitos no original; comparar variantes e registrar seu parecer. Não há assert automática de naturalidade.",
                "human_baseline_observation": "Engasgada perto de 20 s, possivelmente em que; voz estranha em São muito bonitos, 31–33 s.",
                "cases": []}
    output = ROOT / "audio"
    output.mkdir(exist_ok=True)
    for case in cases:
        selected = [boundaries[i] for i in case["indices"]]
        texts = [s["text"] for s in selected]
        joined = " ".join(texts)
        start, end = selected[0]["start_frame"], selected[-1]["end_frame"]
        baseline = original[start:end]
        target_rms = float(np.sqrt(np.mean(np.square(baseline, dtype=np.float64))))
        original_batches = [model._split_phonemes(model.tokenizer.phonemize(t, "pt-br")) for t in texts]
        grouped_batches = model._split_phonemes(model.tokenizer.phonemize(joined, "pt-br"))
        record = {"id": case["id"], "title": case["title"], "reported_seconds": case["reported_seconds"],
                  "source_start_s": start / rate, "source_end_s": end / rate,
                  "original_texts": texts, "combined_text": joined,
                  "grouped_phoneme_count": len(model.tokenizer.phonemize(joined, "pt-br")),
                  "original_internal_batches": [[{"length": len(b), "end": b[-1]} for b in group] for group in original_batches],
                  "grouped_internal_batches": [{"length": len(b), "end": b[-1]} for b in grouped_batches], "variants": []}
        variants = [("original", "Original · divisão anterior · 1,15", texts, 1.15),
                    ("agrupado", "Mesmo texto agrupado · 1,15", [joined], 1.15),
                    ("velocidade", "Divisão anterior · 1,00", texts, 1.0)]
        for key, name, parts, speed in variants:
            if key == "original":
                audio = baseline
                gain = 1.0
            else:
                pieces = []
                for part in parts:
                    data, generated_rate = model.create(part, voice="pm_alex", lang="pt-br", speed=speed)
                    assert generated_rate == rate and np.all(np.isfinite(data))
                    pieces.extend([data, np.zeros(round(rate * .25), dtype=np.float32)])
                audio = np.concatenate(pieces)
                rms = float(np.sqrt(np.mean(np.square(audio, dtype=np.float64))))
                peak = float(np.max(np.abs(audio)))
                gain = min(target_rms / rms, 10 ** (-1 / 20) / peak)
                audio = audio * gain
            assert np.all(np.isfinite(audio)) and 0 < np.max(np.abs(audio)) < 1
            wav = output / f"diagnostic-{case['id']}-{key}.wav"
            mp3 = wav.with_suffix(".mp3")
            sf.write(wav, audio, rate, subtype="PCM_16")
            if key == "original":
                checked, _ = sf.read(wav, dtype="float32")
                assert np.array_equal(checked, baseline), "O recorte WAV original precisa preservar os samples exatamente"
            subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", str(wav), "-b:a", "96k", str(mp3)], check=True)
            subprocess.run(["ffmpeg", "-v", "error", "-i", str(mp3), "-f", "null", "-"], check=True)
            record["variants"].append({"id": key, "name": name, "synthesis_speed": speed,
                                       "grouped": key == "agrupado", "duration_s": round(len(audio) / rate, 3),
                                       "wav": f"audio/{wav.name}", "mp3": f"audio/{mp3.name}",
                                       "wav_sha256": sha(wav), "mp3_sha256": sha(mp3), "gain": gain,
                                       "human_verdict": "reported_problem" if key == "original" else "pending"})
            print(f"{case['id']}/{key}: {len(audio)/rate:.3f} s", flush=True)
        evidence["cases"].append(record)
    (ROOT / "artifact-evidence.json").write_text(json.dumps(evidence, ensure_ascii=False, indent=2), encoding="utf-8")
    full_html = make_html(evidence["cases"], inline=False)
    (ROOT / "artifact-comparison.html").write_text(full_html, encoding="utf-8")
    (ROOT / "artifact-dialogue-inline.html").write_text(make_html([evidence["cases"][1]], inline=True), encoding="utf-8")
    print("Loop preparado; avaliação auditiva das variantes pendente. Nenhuma correção confirmada.", flush=True)


def make_html(cases, inline):
    css = '''body{margin:0;font:16px/1.6 var(--font-sans,system-ui);color:var(--foreground,#24332b)}main{max-width:820px;margin:auto;padding:20px}h1{font-size:1.5rem;line-height:1.25;margin:0 0 16px}h2{font-size:1.12rem;margin:24px 0 12px}p{max-width:72ch;margin:8px 0 16px}.variant{padding:12px 0;border-bottom:1px solid var(--border,#c7d0c8)}audio{width:100%;height:44px}small{color:var(--muted-foreground,#52615a)}summary{cursor:pointer;font-weight:600}details{margin:16px 0}:focus-visible{outline:3px solid var(--ring,#175c48);outline-offset:3px}'''
    if inline:
        css += "main{padding:0}h2{margin-top:0}"
    html = '<!doctype html><html lang="pt-BR"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>VoxLibris · comparação dos trechos sinalizados</title><style>' + css + '</style><main>'
    if not inline:
        html += '<h1>Comparação dos trechos sinalizados</h1><p>Mesma voz Alex, mesmos textos e três condições. Compare original com agrupado para avaliar a divisão; compare original com 1,00 para avaliar a velocidade. Os áudios já têm o parâmetro de síntese indicado: player em 1×.</p>'
    for case in cases:
        html += '<h2>' + case["title"] + '</h2>'
        if case["id"] == "que":
            html += '<p><small>O tempo de 20 s se refere à leitura longa. Neste recorte original, a divisão após “que” aparece perto de 18 s; a posição pode mudar nas variantes.</small></p>'
        if inline:
            html += '<p>Compare o original com as falas agrupadas e com a velocidade 1,00. A melhora ainda depende da sua audição.</p>'
        for variant in case["variants"]:
            payload = base64.b64encode((ROOT / variant["mp3"]).read_bytes()).decode("ascii")
            html += f'<div class="variant"><strong>{variant["name"]}</strong><audio aria-label="{case["id"]}: {variant["name"]}" controls preload="metadata" src="data:audio/mpeg;base64,{payload}"></audio></div>'
        escaped = case["combined_text"].replace("&", "&amp;").replace("<", "&lt;")
        html += '<details><summary>Conferir o texto idêntico nas três condições</summary><p>' + escaped + '</p></details>'
    html += '<p><small>São comparações no computador. Integridade dos arquivos não comprova naturalidade, fidelidade da fala ou funcionamento no Android. O original é um recorte do WAV sinalizado pelo leitor; cada versão usa o mesmo MP3 de 96 kb/s. WAVs também disponíveis localmente para eventual comparação de codec.</small></p></main><script>document.querySelectorAll("audio").forEach(a=>{a.addEventListener("play",()=>{document.querySelectorAll("audio").forEach(b=>{if(a!==b)b.pause()});a.playbackRate=1});a.addEventListener("ratechange",()=>{if(a.playbackRate!==1)a.playbackRate=1});a.addEventListener("loadedmetadata",()=>console.log(a.getAttribute("aria-label")+": "+a.duration.toFixed(2)+" s"))});</script></html>'
    return html


if __name__ == "__main__":
    main()
