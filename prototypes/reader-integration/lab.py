"""DISCARDABLE: prepare/build/install the real Android reader experiment. No global installs."""
import argparse, hashlib, json, os, shutil, subprocess, urllib.request, zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent
CACHE = Path(os.environ['LOCALAPPDATA']) / 'VoxLibris/android-experiment'
TOOLS = Path(os.environ['LOCALAPPDATA']) / 'VoxLibris/reader-integration'
SDK = CACHE / 'sdk'
ASSETS = ROOT / 'app/src/main/assets'
ADB = SDK / 'platform-tools/adb.exe'
PACKAGE = 'org.voxlibris.readerlab'

def run(args, **kw):
    return subprocess.run([str(x) for x in args], check=True, **kw)

def fetch(url, name):
    dest = TOOLS / name
    dest.parent.mkdir(parents=True, exist_ok=True)
    if not dest.exists():
        print('Downloading', name, flush=True)
        with urllib.request.urlopen(url, timeout=180) as src, dest.with_suffix('.partial').open('wb') as out:
            shutil.copyfileobj(src, out)
        dest.with_suffix('.partial').replace(dest)
    return dest

def prepare():
    ASSETS.mkdir(parents=True, exist_ok=True)
    (ROOT / 'app/libs').mkdir(parents=True, exist_ok=True)
    shutil.copy2(CACHE / 'downloads/sherpa-onnx-1.13.8.aar', ROOT / 'app/libs')
    archive = fetch('https://services.gradle.org/distributions/gradle-8.14.1-bin.zip', 'gradle-8.14.1-bin.zip')
    digest = urllib.request.urlopen('https://services.gradle.org/distributions/gradle-8.14.1-bin.zip.sha256').read().decode().strip()
    assert hashlib.file_digest(archive.open('rb'), 'sha256').hexdigest() == digest
    if not (TOOLS / 'gradle-8.14.1/bin/gradle.bat').exists():
        with zipfile.ZipFile(archive) as z: z.extractall(TOOLS)
    if not (SDK / 'platforms/android-36/android.jar').exists():
        run([SDK / 'cmdline-tools/12.0/bin/sdkmanager.bat', f'--sdk_root={SDK}', 'platforms;android-36', 'build-tools;35.0.0'])
    (ROOT / 'local.properties').write_text('sdk.dir=' + SDK.as_posix() + '\n', encoding='utf-8')
    pdfjs = Path('C:/Vibe_Coding/VoxLibris-extraction/prototypes/text-extraction/node_modules/pdfjs-dist')
    target = ASSETS / 'pdfjs'; target.mkdir(exist_ok=True)
    for name in ['pdf.mjs', 'pdf.worker.mjs']:
        shutil.copy2(pdfjs / 'build' / name, target / name)
    shutil.copy2(pdfjs / 'LICENSE', target / 'LICENSE')
    corpus = ASSETS / 'corpus'; corpus.mkdir(exist_ok=True)
    extraction = Path('C:/Vibe_Coding/VoxLibris-extraction/prototypes/text-extraction/local')
    for name in ['casos-controlados.pdf', 'casos-controlados.epub']:
        shutil.copy2(extraction / name, corpus / name)
    books = Path('C:/Vibe_Coding/VoxLibris/Livros')
    for name in ['dom-casmurro.pdf', 'dom-casmurro.epub']:
        shutil.copy2(books / name, corpus / name)
    make_epub(corpus / 'vinculo.epub')
    identities = {'scope': 'DISCARDABLE; identities only, not device evidence', 'readium': '3.1.2',
                  'pdfjs': '6.4.299', 'media3': '1.7.1', 'sherpa': '1.13.8',
                  'tts_inputs': {name: hashlib.file_digest((CACHE / 'kokoro-multi-lang-v1_0' / name).open('rb'), 'sha256').hexdigest()
                                 for name in ['model.onnx', 'voices.bin', 'tokens.txt']},
                  'files': {p.name: {'bytes': p.stat().st_size, 'sha256': hashlib.file_digest(p.open('rb'), 'sha256').hexdigest()}
                            for p in sorted(corpus.iterdir())}}
    (ROOT / 'inputs.json').write_text(json.dumps(identities, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    shutil.copy2(ROOT / 'inputs.json', ASSETS / 'inputs.json')

def make_epub(path):
    """Author-owned, valid EPUB: repeated text, inline nodes, abbreviations, notes, spine order."""
    chapters = {
        'creditos': ('Créditos', '<h1>Créditos</h1><p>Experimento autoral descartável de vínculo entre texto e áudio.</p>'),
        'capitulo1': ('A carta', '<h1>A carta</h1><p id="p1">O Sr. Bento chegou às oito. A lembrança era extraor<span>dinária</span>.</p>'
                      '<p id="p2">— Você voltou? — perguntou Joana. — Voltei, sim!</p>'
                      '<p id="p3">Ele abriu <em>a carta</em> e leu: “Não vá embora.” Depois guardou o guarda-chuva.</p>'
                      '<p id="p4">A janela estava aberta. A janela estava aberta. Mas a segunda tinha uma carta.</p>'
                      '<p id="p5">A visita ao Dr. Álvaro seria às 9h. Ele contou a notícia a Joana<a epub:type="noteref" href="notas.xhtml#n1">1</a>.</p>'
                      '<p id="p6">O menino repetiu: <span>“Amanhã</span><em> voltarei.”</em> E fechou a porta.</p>'
                      '<p id="p7">No fim da rua, a chuva começou. Ninguém disse mais nada.</p>'),
        'capitulo2': ('O regresso', '<h1>O regresso</h1><p id="p8">No dia seguinte, Joana voltou para São Paulo. Levou consigo a carta.</p>'
                      '<p id="p9">O Sr. Bento esperou em silêncio. A janela estava aberta.</p>'),
        'notas': ('Notas', '<h1>Notas</h1><aside epub:type="footnote" id="n1"><p>1. Joana é uma personagem deste corpus autoral.</p></aside>')}
    with zipfile.ZipFile(path, 'w') as z:
        def write(name, value):
            z.writestr(zipfile.ZipInfo(name, date_time=(2026,10,24,12,0,0)), value)
        write('mimetype', 'application/epub+zip')
        write('META-INF/container.xml', '<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>')
        manifest = ''.join(f'<item id="{k}" href="{k}.xhtml" media-type="application/xhtml+xml"/>' for k in chapters)
        spine = ''.join(f'<itemref idref="{k}" linear="{"no" if k=="notas" else "yes"}"/>' for k in chapters)
        write('content.opf', f'<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="uid"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="uid">urn:voxlibris:reader-lab:v1</dc:identifier><dc:title>A carta — vínculo controlado</dc:title><dc:language>pt-BR</dc:language><meta property="dcterms:modified">2026-10-24T12:00:00Z</meta></metadata><manifest>{manifest}<item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/></manifest><spine>{spine}</spine></package>')
        for k, (title, body) in reversed(list(chapters.items())):
            write(f'{k}.xhtml', f'<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" lang="pt-BR"><head><title>{title}</title></head><body>{body}</body></html>')
        nav = ''.join(f'<li><a href="{k}.xhtml">{title}</a></li>' for k, (title, _) in chapters.items())
        write('nav.xhtml', f'<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><head><title>Sumário</title></head><body><nav epub:type="toc"><ol>{nav}</ol></nav></body></html>')

def build():
    env = os.environ.copy(); env['GRADLE_USER_HOME'] = str(CACHE / 'gradle-home')
    run([TOOLS / 'gradle-8.14.1/bin/gradle.bat', '--no-daemon', ':app:assembleDebug'], cwd=ROOT, env=env)

def install():
    run([ADB, 'install', '-r', ROOT / 'app/build/outputs/apk/debug/app-debug.apk'])
    run([ADB, 'shell', 'am', 'start', '-n', PACKAGE + '/.MainActivity'])
    model = CACHE / 'kokoro-multi-lang-v1_0'
    run([ADB, 'push', str(model) + '/.', f'/sdcard/Android/data/{PACKAGE}/files/kokoro/'])

if __name__ == '__main__':
    p = argparse.ArgumentParser(); p.add_argument('action', choices=['prepare', 'build', 'install'])
    globals()[p.parse_args().action]()
