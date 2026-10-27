"""Rebuild the small, authored EPUB corpus used by JVM and Android session tests."""
from pathlib import Path
from zipfile import ZipFile, ZIP_STORED, ZIP_DEFLATED

destination = Path(__file__).resolve().parents[1] / 'app/src/androidTest/assets/epub'
destination.mkdir(parents=True, exist_ok=True)
for edition in (1, 2):
    with ZipFile(destination / f'corpus-{edition}.epub', 'w') as book:
        book.writestr('mimetype', 'application/epub+zip', compress_type=ZIP_STORED)
        files = {
            'META-INF/container.xml': '<container xmlns="urn:oasis:names:tc:opendocument:xmlns:container" version="1.0"><rootfiles><rootfile full-path="OPS/book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>',
            'OPS/book.opf': f'''<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="uid"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="uid">corpus-{edition}</dc:identifier><dc:title>Corpus de leitura</dc:title><dc:language>pt-BR</dc:language><meta property="dcterms:modified">2026-10-27T12:00:00Z</meta></metadata><manifest><item id="front" href="credits.xhtml" media-type="application/xhtml+xml"/><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/><item id="one" href="one.xhtml" media-type="application/xhtml+xml"/><item id="two" href="two.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="front"/><itemref idref="nav"/><itemref idref="one"/><itemref idref="two"/></spine></package>''',
            'OPS/credits.xhtml': '<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Créditos</title></head><body><h1>Créditos</h1><p>Créditos preservados.</p></body></html>',
            'OPS/nav.xhtml': '<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><head><title>Sumário</title></head><body><nav epub:type="toc"><h1>Sumário</h1><ol><li><a href="one.xhtml#story">Capítulo um</a></li><li><a href="two.xhtml">Capítulo dois</a></li></ol></nav><nav epub:type="landmarks"><ol><li><a epub:type="bodymatter" href="one.xhtml#story">Começo da narrativa</a></li></ol></nav></body></html>',
            'OPS/one.xhtml': f'<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><head><title>Capítulo um</title></head><body epub:type="bodymatter"><h1 id="story">Capítulo um</h1><p>A mesma frase.</p><p>A mesma frase.</p><p>Um <em>trecho inline</em> continua. Guarda-chuva e palavra-\npartida permanecem.</p><p>Uma nota<a epub:type="noteref" href="#note">1</a> sob demanda.</p><aside epub:type="footnote" id="note"><p>Conteúdo da nota, fora da narrativa.</p></aside>{"".join(f"<p>Parágrafo {i}: A leitura continua pelo caminho de casa e preserva cada ocorrência.</p>" for i in range(35))}</body></html>',
            'OPS/two.xhtml': '<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Capítulo dois</title></head><body><h1>Capítulo dois</h1><p>A mesma frase.</p><p>Outra edição.</p></body></html>',
        }
        for name, text in files.items():
            book.writestr(name, text.encode('utf-8'), compress_type=ZIP_DEFLATED)
