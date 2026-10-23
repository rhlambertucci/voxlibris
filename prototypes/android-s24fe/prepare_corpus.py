"""Preserve the reference text, grouping short dialogue and splitting only at sentence ends."""
import hashlib
import json
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parent
SOURCE = ROOT.parent / 'voice-audition'


def main():
    original_path = SOURCE / 'long-corpus.json'
    original = json.loads(original_path.read_text(encoding='utf-8'))
    comparisons = json.loads((SOURCE / 'artifact-evidence.json').read_text(encoding='utf-8'))
    diagnostics = [case['combined_text'] for case in comparisons['cases']]
    # Keep ordinary paragraphs intact up to 650 characters; longer ones split at
    # sentence boundaries. No comma split and no fixed 250 ms silence insertion.
    pieces = []
    for paragraph in original['paragraphs']:
        if len(paragraph) <= 650:
            pieces.append(paragraph)
            continue
        current = ''
        for sentence in re.split(r'(?<=[.!?])\s+', paragraph):
            if current and len(current) + len(sentence) + 1 > 350:
                pieces.append(current)
                current = ''
            current = (current + ' ' + sentence).strip()
        if current:
            pieces.append(current)
    grouped = []
    pending = ''
    for piece in pieces:
        if pending and len(pending) + len(piece) + 1 > 650:
            grouped.append(pending)
            pending = ''
        pending = (pending + ' ' + piece).strip()
        if len(pending) >= 100:
            grouped.append(pending)
            pending = ''
    if pending:
        grouped.append(pending)
    expected = ' '.join(original['paragraphs'])
    if ' '.join(grouped) != expected:
        raise RuntimeError('Corpus changed during segmentation')
    corpus = {
        'work': original['work'], 'author': original['author'],
        'source': original['source'], 'source_sha256': hashlib.sha256(original_path.read_bytes()).hexdigest(),
        'method': 'No text omitted; intact paragraphs <=650 chars; sentence splitting above that; short context grouped to >=100 chars where possible; no synthetic inter-chunk silence.',
        'sustained_repetition': 'Repeat corpus while synthesizing anew, without caching PCM; session length measured at output.',
        'diagnostics': diagnostics, 'sustained': grouped,
        'continuity_probe': [diagnostics[0], *grouped[28:32]],
        'continuity_probe_method': 'Grouped diagnostic paragraph followed by sustained chunks 28-31. Exercises the short-buffer/long-next-inference pattern observed near nine minutes. Uses real synthesis and output, not a timing simulation.',
        'whole_text_identity_verified': True,
    }
    assets = ROOT / 'app/src/main/assets'
    assets.mkdir(parents=True, exist_ok=True)
    (assets / 'corpus.json').write_text(json.dumps(corpus, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    print(f'{len(grouped)} sustained chunks; {len(diagnostics)} grouped comparisons; text identity verified.')


if __name__ == '__main__':
    main()
