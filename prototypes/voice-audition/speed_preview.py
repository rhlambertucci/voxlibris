"""PROTÓTIPO: amostra de Alex em reprodução 2x, sem nova síntese ou teste Android."""
import base64
import hashlib
import json
from pathlib import Path
import subprocess

import numpy as np
import soundfile as sf

root = Path(__file__).resolve().parent
manifest = json.loads((root / "manifest.json").read_text(encoding="utf-8"))
original = next(s for s in manifest["samples"] if s["id"] == "A-narracao-1")
source = root / original["wav"]
assert hashlib.sha256(source.read_bytes()).hexdigest() == original["wav_sha256"]
wav = root / "audio/A-narracao-playback-2.wav"
mp3 = wav.with_suffix(".mp3")
subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", str(source), "-af", "atempo=2.0", str(wav)], check=True)
subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", str(wav), "-b:a", "96k", str(mp3)], check=True)
audio, rate = sf.read(wav)
assert rate == 24000 and audio.ndim == 1 and np.all(np.isfinite(audio))
assert 0 < np.max(np.abs(audio)) < 1
duration = len(audio) / rate
assert abs(original["duration_s"] / duration - 2) < .05
subprocess.run(["ffmpeg", "-v", "error", "-i", str(mp3), "-f", "null", "-"], check=True)
evidence = {
    "source_id": original["id"], "source_wav_sha256": original["wav_sha256"],
    "source_duration_s": original["duration_s"], "output_duration_s": round(duration, 3),
    "method": "FFmpeg atempo=2.0, aceleração de reprodução com preservação de pitch; síntese original 1.0. Player 1x.",
    "mp3_sha256": hashlib.sha256(mp3.read_bytes()).hexdigest(), "mp3_kbps": 96,
    "mp3_decoded_without_error": True, "human_2x_verdict": "pending", "android_validated": False,
}
(root / "speed-evidence.json").write_text(json.dumps(evidence, ensure_ascii=False, indent=2), encoding="utf-8")
src = "data:audio/mpeg;base64," + base64.b64encode(mp3.read_bytes()).decode("ascii")
html = f'''<!doctype html><html lang="pt-BR"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<style>body{{margin:0;font:16px/1.6 var(--font-sans,system-ui);color:var(--foreground,#25352d)}}p{{margin:0 0 14px}}audio{{width:100%;height:44px}}small{{color:var(--muted-foreground,#58655e)}}:focus-visible{{outline:3px solid var(--ring,#175c48);outline-offset:3px}}</style>
<p><strong>Alex · narração completa em 2×</strong></p><audio aria-label="Ouvir Alex em duas vezes" controls preload="metadata" src="{src}"></audio>
<p><small>Trecho de {original['duration_s']:.1f} s acelerado para {duration:.1f} s, com preservação da altura da voz. O áudio já está em 2×; mantenha o player em 1×. Experimento no computador, ainda sem validação no Android.</small></p>
<script>const a=document.querySelector('audio');a.addEventListener('ratechange',()=>{{if(a.playbackRate!==1)a.playbackRate=1}});a.addEventListener('loadedmetadata',()=>console.log('Áudio 2x carregado: '+a.duration.toFixed(2)+' s'));</script></html>'''
(root / "speed-2x.html").write_text(html, encoding="utf-8")
print(json.dumps(evidence, ensure_ascii=False))
