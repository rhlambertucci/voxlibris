// PDF.js bruto: preservar itens, coordenadas e páginas antes de qualquer limpeza.
import fs from 'node:fs';
import {getDocument,version} from 'pdfjs-dist/legacy/build/pdf.mjs';
const input=process.argv[2], output=process.argv[3];
const loading=getDocument({data:new Uint8Array(fs.readFileSync(input)),useSystemFonts:true});
const doc=await loading.promise;
const pages=[]; const started=performance.now();
for(let number=1;number<=doc.numPages;number++){
  const page=await doc.getPage(number), content=await page.getTextContent();
  const items=content.items.filter(x=>'str' in x).map((x,i)=>({index:i,text:x.str,x:x.transform[4],y:x.transform[5],width:x.width,height:x.height,eol:x.hasEOL}));
  pages.push({page:number,width:page.view[2]-page.view[0],height:page.view[3]-page.view[1],items,text:items.map(x=>x.text+(x.eol?'\n':' ')).join('')});
  page.cleanup();
}
fs.writeFileSync(output,JSON.stringify({engine:'PDF.js',version,elapsedMs:performance.now()-started,pages},null,2));
console.log(JSON.stringify({version,pages:pages.length,elapsedMs:performance.now()-started}));
await loading.destroy();
