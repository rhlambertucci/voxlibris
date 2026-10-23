"""Publica somente corpus autoral, métricas e trechos; originais e extrações completas ficam locais."""
import base64, difflib, hashlib, json, re, sys
from pathlib import Path
ROOT=Path(__file__).parent
LOCAL=ROOT/'local'
EVIDENCE=ROOT/'evidence'
BOOKS=Path(sys.argv[1]) if len(sys.argv)>1 else Path('C:/Vibe_Coding/VoxLibris/Livros')
EVIDENCE.mkdir(exist_ok=True)
def read(name): return json.loads((LOCAL/name).read_text(encoding='utf-8'))
def write(path,value): path.write_text(json.dumps(value,ensure_ascii=False,indent=2),encoding='utf-8')
def norm(text): return ' '.join(text.split())
native,js=read('native-cases.json'),read('pdfjs-cases.json')
nd,jd=read('native-dom.json'),read('pdfjs-dom.json')
epub=read('epub.json')
refs=read('references.json')
comparisons=[]
for a,b in zip(nd['pages'],jd['pages']):
    aa,bb=norm(a['text']),norm(b['text'])
    if aa!=bb:
        comparisons.append({'page':a['page'],'ratio':difflib.SequenceMatcher(None,aa,bb,autojunk=False).ratio(),'nativeChars':len(aa),'pdfjsChars':len(bb)})
metrics={'pdfPages':len(jd['pages']),'pagesIdenticalAfterWhitespaceNormalization':len(jd['pages'])-len(comparisons),'differentPages':comparisons,
 'native':{k:nd[k] for k in ['engine','sdk','model','execution','elapsedMs']},'pdfjs':{'version':jd['version'],'elapsedMs':jd['elapsedMs']},
 'epubSpineItems':len(epub['chapters']),'epubBlocks':sum(len(c['blocks']) for c in epub['chapters']),
 'caution':'Igualdade entre extratores não é referência independente nem prova de fidelidade integral. Tempos de escopos diferentes, sem ranking de desempenho.'}
write(EVIDENCE/'metrics.json',metrics)
write(EVIDENCE/'controlled-native.json',native)
write(EVIDENCE/'controlled-pdfjs.json',js)
write(EVIDENCE/'references.json',refs)
write(EVIDENCE/'controlled-epub.json',read('epub-cases.json'))
manifest={}
for path in [LOCAL/'casos-controlados.pdf',LOCAL/'casos-controlados.epub',BOOKS/'dom-casmurro.pdf',BOOKS/'dom-casmurro.epub']:
    manifest[path.name]={'bytes':path.stat().st_size,'sha256':hashlib.sha256(path.read_bytes()).hexdigest(),'origin':'Corpus autoral do experimento' if path.name.startswith('casos') else 'Arquivo local disponibilizado no projeto; original não publicado'}
write(EVIDENCE/'inputs.json',manifest)
import shutil
for suffix in ['pdf','epub']: shutil.copyfile(LOCAL/f'casos-controlados.{suffix}',EVIDENCE/f'casos-controlados.{suffix}')

# Referência transcrita da página renderizada; não derivada do resultado do extrator.
expected_dom='CAPÍTULO II / DO LIVRO Agora que expliquei o título, passo a escrever o livro. Antes disso, porém, digamos os motivos que me põem a pena na mão.'
assert norm(jd['pages'][1]['text']).startswith(expected_dom)
assert norm(nd['pages'][1]['text']).startswith(expected_dom)
samples=[]
for ref in refs:
    page=ref['page']
    samples.append({'title':f"PDF · {ref['case']}",'kind':'pdf','reference':ref['expected'],'native':native['pages'][page-1]['text'],'pdfjs':js['pages'][page-1],
      'note':ref['note'],'sha':manifest['casos-controlados.pdf']['sha256']})
samples.append({'title':'Dom Casmurro · PDF, página 2','kind':'pdf','reference':expected_dom,'native':nd['pages'][1]['text'],'pdfjs':jd['pages'][1],
 'note':'Referência independente somente do título e primeiro parágrafo, conferida na página renderizada. O restante é exibido para inspeção; a referência não representa a página inteira.','sha':manifest['dom-casmurro.pdf']['sha256']})
chap=epub['chapters'][6]
samples.append({'title':'Dom Casmurro · EPUB, começo da narrativa','kind':'epub','reference':'CAPÍTULO I — Do título (conferir o primeiro parágrafo abaixo)','text':'\n\n'.join(b['text'] for b in chap['blocks'][:5]),'locator':{'fileSha256':epub['sha256'],'spine':6,'href':chap['href'],'block':1,'offset':0},
 'note':'Antes da narrativa há créditos e sumário. Nenhum item foi apagado. Este ensaio ZIP/XHTML em Python não executa Readium nem comprova sua extração no Android.'})
ec=read('epub-cases.json')
samples.append({'title':'EPUB · ordem dos capítulos e palavra em span','kind':'epub','reference':'Capítulo I\n— Você voltou? A lembrança era extraordinária.\nEla guardou o guarda-chuva.\nCapítulo II\nDepois, Joana voltou para São Paulo.',
 'text':'\n'.join(b['text'] for c in ec['chapters'] for b in c['blocks']), 'locator':{'href':'a.xhtml','block':1,'offset':0},
 'note':'O ZIP guarda b.xhtml antes de a.xhtml; o spine determina a ordem correta. O span divide extraordinária no código, sem criar espaço no texto.'})
write(EVIDENCE/'samples.json',samples)

# Retomada de dados, não de reprodução: o trecho resolve de volta ao mesmo item.
loc={'fileSha256':manifest['dom-casmurro.pdf']['sha256'],'page':2,'item':4,'offset':0}
assert jd['pages'][loc['page']-1]['items'][loc['item']]['index']==loc['item']
loc['text']=jd['pages'][1]['items'][4]['text']
write(EVIDENCE/'locator-example.json',loc)

html=r'''<!doctype html><html lang="pt-BR"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Fidelidade de EPUB e PDF · experimento descartável</title>
<style>
body{font:15px/1.55 var(--font-sans,system-ui);color:var(--foreground,#243044);margin:0}h2{font-size:22px;margin:0 0 8px}h3{font-size:16px;margin:16px 0 6px}p{margin:8px 0}small,.muted{color:var(--muted-foreground,#667085)}select,button{font:inherit;max-width:100%;padding:9px;border:1px solid var(--border,#c7cdd4);border-radius:7px;background:var(--card,#fff);color:inherit}button{cursor:pointer}label{display:block;margin:8px 0}pre{white-space:pre-wrap;overflow-wrap:anywhere;font:14px/1.6 var(--font-sans,system-ui);margin:0}section,.panel{border:1px solid var(--border,#d2d5da);border-radius:10px;padding:16px;margin:12px 0}section{background:var(--card,white)}.grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(240px,1fr));gap:12px}.grid section{margin:0}summary{cursor:pointer;font-weight:600}.controls{display:flex;gap:12px;flex-wrap:wrap}.status{padding:10px;background:var(--secondary,#f1f4f7);border-radius:8px}code{word-break:break-all}#transformed{border-left:3px solid var(--accent,#497e99)}button:focus-visible,select:focus-visible{outline:3px solid var(--ring,#327ab4)}
</style>
<h2>Quando o texto fica fiel o suficiente para narrar?</h2>
<p>Experimento descartável: compare a referência com o texto realmente extraído. As opções abaixo mostram o efeito de regras simples; nenhuma delas garante leitura correta de qualquer PDF.</p>
<p class="status">Executado: PDF nativo no S24 FE (Android 16), PDF.js no Windows e EPUB por spine/XHTML no Windows. PDF.js em Android, Readium real e integração com voz continuam pendentes.</p>
<label for="sample">Caso para inspecionar</label><select id="sample"></select>
<p id="note" class="muted"></p>
<section><h3>Referência editorial</h3><pre id="reference"></pre></section>
<div id="pdf"><div class="grid"><section><h3>Extração nativa · S24 FE</h3><pre id="native"></pre></section><section><h3>PDF.js · texto bruto</h3><pre id="raw"></pre></section></div>
<section><h3>Experimente uma regra de leitura sobre o PDF.js</h3>
<div class="controls"><label>Ordem <select id="mode"><option value="raw">Do arquivo</option><option value="rows">De cima para baixo</option><option value="columns">Duas colunas, esquerda primeiro</option></select></label></div>
<label><input type="checkbox" id="margins"> Excluir faixa superior/inferior de 45 pontos (apenas esta demonstração)</label>
<label><input type="checkbox" id="hyphens"> Unir toda palavra quebrada por hífen (observe o caso “hifen-ambiguo”)</label>
<pre id="transformed"></pre><p id="state" class="muted"></p>
<details><summary>Trechos excluídos pela regra de margem</summary><pre id="removed"></pre></details>
<details><summary>Vínculo com a página e os trechos originais</summary><pre id="locator"></pre></details></section></div>
<section id="epub"><h3>EPUB · texto obtido em ordem de leitura</h3><pre id="epubtext"></pre><details><summary>Localizador experimental</summary><pre id="epublocator"></pre></details></section>
<details class="panel"><summary>Como comparar os casos</summary><p>1. Em “colunas-intercaladas”, compare a ordem do arquivo com “Duas colunas” e exclua margens. 2. Em “ordem-invertida”, tente “De cima para baixo”. 3. Em “hifens-nota”, una hifens e confira a nota. 4. Em “hifen-ambiguo”, a mesma união estraga guarda-chuva. 5. Página sem texto precisa de aviso, nunca de salto silencioso.</p></details>
<p><strong>Limite deste ensaio:</strong> o PDF.js preserva coordenadas para experimentar correções. A extração nativa testada não forneceu essas coordenadas. Retomada aqui é vínculo de texto; não mede ponto audível, destaque, morte de processo ou memória com TTS.</p>
<script>
const samples=__DATA__;
const $=id=>document.getElementById(id);
// Transformação pura: cada item mantém o índice original, inclusive após reordenação.
function transform(page,mode,margins,hyphens){
 const removed=[], kept=[];
 for(const item of page.items){if(margins&&(item.y>page.height-45||item.y<45))removed.push(item);else kept.push(item)}
 let ordered=[...kept];
 if(mode==='rows')ordered.sort((a,b)=>Math.abs(a.y-b.y)<3?a.x-b.x:b.y-a.y);
 if(mode==='columns')ordered.sort((a,b)=>{const ac=a.x<page.width/2?0:1,bc=b.x<page.width/2?0:1;return ac-bc||(Math.abs(a.y-b.y)<3?a.x-b.x:b.y-a.y)});
 let text=ordered.map(x=>x.text).filter(x=>x.trim()).join('\n');
 if(hyphens)text=text.replace(/([\p{L}])-\n(?=[\p{L}])/gu,'$1');
 return {text,removed,ordered};
}
samples.forEach((s,i)=>{$('sample').add(new Option(s.title,i))});
function render(){const s=samples[Number($('sample').value)];$('reference').textContent=s.reference||'(Sem texto: figura, sem OCR)';$('note').textContent=s.note;$('pdf').hidden=s.kind!=='pdf';$('epub').hidden=s.kind!=='epub';
 if(s.kind==='epub'){$('epubtext').textContent=s.text;$('epublocator').textContent=JSON.stringify(s.locator,null,2);return}
 $('native').textContent=s.native.trim()||'(Nenhum texto)';$('raw').textContent=s.pdfjs.text.trim()||'(Nenhum texto)';
 const r=transform(s.pdfjs,$('mode').value,$('margins').checked,$('hyphens').checked);
 $('transformed').textContent=r.text||'(Nenhum texto)';$('removed').textContent=r.removed.map(x=>x.text).join('\n')||'(Nenhum)';
 $('state').textContent=`Página ${s.pdfjs.page} · ${r.ordered.length} itens mantidos · ${r.removed.length} excluídos. Regra explícita, sem aprovação automática.`;
 $('locator').textContent=JSON.stringify({fileSha256:s.sha,page:s.pdfjs.page,items:r.ordered.map(x=>x.index),policy:$('mode').value,margin:$('margins').checked,joinHyphens:$('hyphens').checked},null,2);
}
$('sample').onchange=()=>{$('mode').value='raw';$('margins').checked=false;$('hyphens').checked=false;render()};
['mode','margins','hyphens'].forEach(id=>$(id).onchange=render);render();
console.log('Review ready:',samples.length,'scenarios');
</script></html>'''
html=html.replace('__DATA__',json.dumps(samples,ensure_ascii=False).replace('</','<\\/'))
(ROOT/'review.html').write_text(html,encoding='utf-8')
print(json.dumps(metrics,ensure_ascii=True))
