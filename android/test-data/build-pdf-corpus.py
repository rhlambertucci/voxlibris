"""Rebuild an authored PDF corpus without external libraries or personal books."""
from pathlib import Path

out = Path(__file__).resolve().parents[1] / 'app/src/androidTest/assets/pdf'
out.mkdir(parents=True, exist_ok=True)

def build(name, pages, note=False):
    objects = [b'', b'', b'<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>']
    page_ids = []
    for n, lines in enumerate(pages, 1):
        page_id = len(objects) + 1
        page_ids.append(page_id)
        commands = []
        for x, y, text in lines:
            escaped = text.replace('\\', '\\\\').replace('(', '\\(').replace(')', '\\)')
            commands.append(f'BT /F1 12 Tf {x} {y} Td ({escaped}) Tj ET')
        stream = '\n'.join(commands).encode('cp1252')
        annotation = f' /Annots [{page_id + 2} 0 R]' if note and n == 1 else ''
        objects.append(f'<< /Type /Page /Parent 2 0 R /MediaBox [0 0 600 800] /Resources << /Font << /F1 3 0 R >> >> /Contents {page_id + 1} 0 R{annotation} >>'.encode())
        objects.append(b'<< /Length ' + str(len(stream)).encode() + b' >>\nstream\n' + stream + b'\nendstream')
        if annotation:
            objects.append(b'<< /Type /Annot /Subtype /Text /Rect [10 680 30 700] /Contents (Nota sob demanda.) >>')
    outline_id = len(objects) + 1
    objects.extend([
        f'<< /Type /Outlines /First {outline_id + 1} 0 R /Last {outline_id + 1} 0 R /Count 1 >>'.encode(),
        f'<< /Title (Primeiro capitulo) /Parent {outline_id} 0 R /Dest [{page_ids[0]} 0 R /Fit] >>'.encode()
    ])
    objects[0] = f'<< /Type /Catalog /Pages 2 0 R /Outlines {outline_id} 0 R >>'.encode()
    objects[1] = f'<< /Type /Pages /Count {len(pages)} /Kids [{" ".join(f"{p} 0 R" for p in page_ids)}] >>'.encode()
    data = bytearray(b'%PDF-1.7\n%\xe2\xe3\xcf\xd3\n')
    offsets = [0]
    for i, obj in enumerate(objects, 1):
        offsets.append(len(data))
        data.extend(f'{i} 0 obj\n'.encode() + obj + b'\nendobj\n')
    xref = len(data)
    data.extend(f'xref\n0 {len(offsets)}\n0000000000 65535 f \n'.encode())
    for offset in offsets[1:]:
        data.extend(f'{offset:010} 00000 n \n'.encode())
    data.extend(f'trailer\n<< /Size {len(offsets)} /Root 1 0 R >>\nstartxref\n{xref}\n%%EOF\n'.encode())
    (out / name).write_bytes(data)

build('one-column.pdf', [
    [(50, 780, 'Corpus autoral'), (50, 700, 'Guarda-chuva. Palavra-'), (50, 680, 'partida continua.'), (290, 20, '1')],
    [(50, 780, 'Corpus autoral'), (50, 700, 'A mesma frase. A mesma frase.'), (290, 20, '2')],
    [(50, 780, 'Corpus autoral'), (50, 700, 'Fim do corpus.'), (290, 20, '3')],
], note=True)
build('columns.pdf', [[(50, 700, 'Coluna esquerda.'), (330, 700, 'Coluna direita.'), (50, 680, 'Continua esquerda.'), (330, 680, 'Continua direita.')]])
build('reverse.pdf', [[(50, 300, 'Fim desenhado primeiro.'), (50, 700, 'Inicio desenhado depois.')]])
build('gap.pdf', [[(50, 700, 'Antes da lacuna.')], [], [(50, 700, 'Depois da lacuna.')]])
build('blank.pdf', [[]])
