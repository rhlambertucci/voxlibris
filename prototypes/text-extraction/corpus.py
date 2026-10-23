"""Corpus autoral descartável e extração EPUB por spine; não é Readium."""
import hashlib, json, posixpath, sys, zipfile
from pathlib import Path
from xml.etree import ElementTree as ET
from bs4 import BeautifulSoup
from reportlab.pdfgen import canvas

ROOT = Path(__file__).parent
OUT = ROOT / 'local'
OUT.mkdir(exist_ok=True)
def save(name, value):
    (OUT / name).write_text(json.dumps(value, ensure_ascii=False, indent=2), encoding='utf-8')
def epub(path):
    with zipfile.ZipFile(path) as z:
        container = ET.fromstring(z.read('META-INF/container.xml'))
        opf = next(e for e in container.iter() if e.tag.endswith('rootfile')).attrib['full-path']
        package = ET.fromstring(z.read(opf))
        manifest = {e.attrib['id']:e.attrib for e in package.iter() if e.tag.endswith('}item')}
        chapters = []
        for index, ref in enumerate(e for e in package.iter() if e.tag.endswith('}itemref')):
            item = manifest[ref.attrib['idref']]
            href = posixpath.normpath(posixpath.join(posixpath.dirname(opf),item['href']))
            soup = BeautifulSoup(z.read(href), 'xml')
            body = soup.find('body')
            blocks = []
            if body:
                for n, block in enumerate(body.find_all(['h1','h2','h3','p','li'])):
                    if block.find_parent(['p','li']): continue
                    text = ' '.join(block.get_text().split())
                    if text: blocks.append({'ordinal':n,'id':block.get('id'),'text':text})
            chapters.append({'spine':index,'href':href,'linear':ref.attrib.get('linear','yes'),'blocks':blocks})
        return {'sha256':hashlib.sha256(Path(path).read_bytes()).hexdigest(),'chapters':chapters}

if __name__ == '__main__':
    # Original próprio: cada página tem uma referência editorial explícita.
    c = canvas.Canvas(str(OUT/'casos-controlados.pdf'),pagesize=(600,800))
    refs = []
    cases = [
      ('simples',[(55,700,'CAPÍTULO I'),(55,670,'A menina abriu a janela. A chuva tinha acabado.'),(55,645,'- Você voltou? - perguntou Joana.'),(55,620,'- Voltei. O coração ficou em São Paulo.')], 'CAPÍTULO I A menina abriu a janela. A chuva tinha acabado. - Você voltou? - perguntou Joana. - Voltei. O coração ficou em São Paulo.'),
      ('hifens-nota',[(55,770,'CADERNO DO VIAJANTE'),(55,700,'A lembrança era extraor-'),(55,680,'dinária. Ele guardou o guarda-chuva.'),(55,650,'O velho esperou em silêncio. [1] Depois saiu.'),(55,90,'[1] Silêncio: ausência de resposta.'),(290,30,'2')], 'A lembrança era extraordinária. Ele guardou o guarda-chuva. O velho esperou em silêncio. [1] Depois saiu. [1] Silêncio: ausência de resposta.'),
      ('colunas-intercaladas',[(55,770,'CADERNO DO VIAJANTE'),(55,700,'ESQUERDA: Maria chegou.'),(325,700,'DIREITA: Paulo esperou.'),(55,680,'Ela abriu a porta.'),(325,680,'Ele acendeu a luz.'),(55,660,'E encontrou uma carta.'),(325,660,'E leu ate o fim.'),(290,30,'3')], 'ESQUERDA: Maria chegou. Ela abriu a porta. E encontrou uma carta. DIREITA: Paulo esperou. Ele acendeu a luz. E leu ate o fim.'),
      ('ordem-invertida',[(55,770,'CADERNO DO VIAJANTE'),(55,660,'Terceiro: a carta foi lida.'),(55,680,'Segundo: a porta foi aberta.'),(55,700,'Primeiro: Maria chegou.'),(290,30,'4')], 'Primeiro: Maria chegou. Segundo: a porta foi aberta. Terceiro: a carta foi lida.'),
      ('pagina-sem-texto',[], ''),
      ('hifen-ambiguo',[(55,700,'O guarda-'),(55,680,'chuva ficou ali.')], 'O guarda-chuva ficou ali.')
    ]
    for index,(name,lines,expected) in enumerate(cases,1):
        c.setFont('Helvetica',12)
        for x,y,text in lines: c.drawString(x,y,text)
        if not lines:
            c.setFillColorRGB(.2,.3,.4); c.rect(80,100,400,550,fill=1)
        c.showPage()
        refs.append({'page':index,'case':name,'expected':expected,'note':'Referência de ordem editorial; cabeçalho e número de página excluídos, nota mantida no fim.'})
    c.save()
    save('references.json',refs)
    # A ordem física do ZIP é contrária à leitura: o spine deve vencer.
    with zipfile.ZipFile(OUT/'casos-controlados.epub','w') as z:
        z.writestr('mimetype','application/epub+zip')
        z.writestr('META-INF/container.xml','<container xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="content.opf"/></rootfiles></container>')
        z.writestr('content.opf','<package xmlns="http://www.idpf.org/2007/opf" version="3.0"><metadata/><manifest><item id="a" href="a.xhtml" media-type="application/xhtml+xml"/><item id="b" href="b.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="a"/><itemref idref="b"/></spine></package>')
        z.writestr('b.xhtml','<html xmlns="http://www.w3.org/1999/xhtml"><body><h1>Capítulo II</h1><p id="b1">Depois, Joana voltou para São Paulo.</p></body></html>')
        z.writestr('a.xhtml','<html xmlns="http://www.w3.org/1999/xhtml"><body><h1>Capítulo I</h1><p id="a1">— Você voltou? A lembrança era extraor<span>dinária</span>.</p><p id="a2">Ela guardou o guarda-chuva.</p></body></html>')
    save('epub-cases.json',epub(OUT/'casos-controlados.epub'))
    if len(sys.argv)>1:
        result=epub(sys.argv[1]); save('epub.json',result)
        print('EPUB',len(result['chapters']),'spine items;',sum(len(x['blocks']) for x in result['chapters']),'blocks')
        print(json.dumps(result['chapters'][:2],ensure_ascii=True)[:1000])
