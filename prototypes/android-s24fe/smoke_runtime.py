"""HOST-ONLY compatibility check. This is never an Android performance result."""
import hashlib
import json
import os
from pathlib import Path
import time
import numpy as np
import sherpa_onnx
import onnxruntime as ort

root = Path(__file__).resolve().parent
model = Path(os.environ['LOCALAPPDATA']) / 'VoxLibris/android-experiment/kokoro-multi-lang-v1_0'
config = sherpa_onnx.OfflineTtsConfig(
    model=sherpa_onnx.OfflineTtsModelConfig(
        kokoro=sherpa_onnx.OfflineTtsKokoroModelConfig(
            model=str(model / 'model.onnx'), voices=str(model / 'voices.bin'),
            tokens=str(model / 'tokens.txt'), data_dir=str(model / 'espeak-ng-data'), lang='pt-br'),
        num_threads=4, provider='cpu'), max_num_sentences=1, silence_scale=1.0)
tts = sherpa_onnx.OfflineTts(config)
texts = json.loads((root / 'app/src/main/assets/corpus.json').read_text(encoding='utf-8'))['diagnostics']
results = []
for voice, sid in [('pm_alex', 43), ('pm_santa', 44), ('pf_dora', 42)]:
    started = time.perf_counter()
    audio = tts.generate(texts[1], sid=sid, speed=1.15)
    elapsed = time.perf_counter() - started
    samples = np.asarray(audio.samples, dtype=np.float32)
    assert len(samples) and np.isfinite(samples).all() and np.abs(samples).max() > .001
    results.append({'voice': voice, 'sid': sid, 'sample_rate': audio.sample_rate,
                    'audio_seconds': len(samples) / audio.sample_rate,
                    'host_generation_seconds_not_android': elapsed,
                    'pcm_float32_sha256': hashlib.sha256(samples.tobytes()).hexdigest(),
                    'finite_nonempty_nonzero': True})
session = ort.InferenceSession(str(model / 'model.onnx'), providers=['CPUExecutionProvider'])
out = {'scope': 'Windows host compatibility only; not Android measurements or human audibility approval',
       'runtime': sherpa_onnx.__version__, 'frontend': 'pt-br',
       'graph_metadata': session.get_modelmeta().custom_metadata_map, 'samples': results}
(root / 'host-compatibility.json').write_text(json.dumps(out, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
print(json.dumps(out, ensure_ascii=False, indent=2))
