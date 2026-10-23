(() => {
'use strict';

/* ============================================================
   Ícones — um único traço, 24×24
   ============================================================ */
const ICONS = {
  back:'<path d="M15 5l-7 7 7 7"/>',
  menu:'<path d="M4 7h16M4 12h16M4 17h16"/>',
  home:'<path d="M4 11l8-7 8 7v8a1 1 0 0 1-1 1h-4.5v-6h-5v6H5a1 1 0 0 1-1-1z"/>',
  shelf:'<path d="M5 4h3v16H5zM10.5 4h3v16h-3z"/><path d="M16 6.2l2.9.8-4.2 14-2.9-.8z"/>',
  compass:'<circle cx="12" cy="12" r="9"/><path d="M15.6 8.4l-2.1 5.1-5.1 2.1 2.1-5.1z"/>',
  user:'<circle cx="12" cy="8" r="3.6"/><path d="M4.5 20.5c.8-3.7 4-5.5 7.5-5.5s6.7 1.8 7.5 5.5"/>',
  play:'<path d="M8 5.2l10.5 6.8L8 18.8z"/>',
  pause:'<path d="M9 5v14M15 5v14"/>',
  plus:'<path d="M12 5v14M5 12h14"/>',
  search:'<circle cx="11" cy="11" r="6.5"/><path d="m16 16 4 4"/>',
  check:'<path d="m5 12.5 4.5 4.5L19 6.5"/>',
  alert:'<path d="M12 4.5 3.2 20h17.6z"/><path d="M12 10v4.2M12 17.2h.01"/>',
  download:'<path d="M12 4v11M7 10.5l5 5 5-5M5 20h14"/>',
  sliders:'<path d="M4 8h9M17 8h3M4 16h3M11 16h9"/><circle cx="15" cy="8" r="2"/><circle cx="9" cy="16" r="2"/>',
  clock:'<circle cx="12" cy="12" r="8"/><path d="M12 7.5V12l3 2"/>',
  book:'<path d="M4 5.5A2.5 2.5 0 0 1 6.5 3H11v18H6.5A2.5 2.5 0 0 0 4 23.5z"/><path d="M20 5.5A2.5 2.5 0 0 0 17.5 3H13v18h4.5A2.5 2.5 0 0 1 20 23.5z"/>',
  wave:'<path d="M4 10v4M8 6.5v11M12 8.5v7M16 4v16M20 9.5v5"/>',
  close:'<path d="M6 6l12 12M18 6 6 18"/>',
  right:'<path d="M9 5l7 7-7 7"/>',
  left:'<path d="M15 5l-7 7 7 7"/>',
  back15:'<path d="M11 6 4.5 12l6.5 6z"/><path d="M19.5 6v12"/>',
  fwd15:'<path d="M13 6l6.5 6-6.5 6z"/><path d="M4.5 6v12"/>',
  more:'<circle cx="6" cy="12" r="1.4"/><circle cx="12" cy="12" r="1.4"/><circle cx="18" cy="12" r="1.4"/>',
  wifi:'<path d="M4 9.5a13 13 0 0 1 16 0M7 13a8.5 8.5 0 0 1 10 0M10 16.5a3.6 3.6 0 0 1 4 0"/><circle cx="12" cy="19.5" r=".9"/>',
  plane:'<path d="M2.5 13.5 21 7l-3.5 8.5-4-1.5-2.5 4-1-4.5z"/>',
  trash:'<path d="M4 7h16M9 7V4.5h6V7M6.5 7l1 13h9l1-13"/>',
  lock:'<rect x="5" y="10.5" width="14" height="10" rx="2.5"/><path d="M8.5 10.5V7.5a3.5 3.5 0 0 1 7 0v3"/>',
  cloud:'<path d="M7 18a4 4 0 0 1-.4-8 5.5 5.5 0 0 1 10.6 1.2A3.5 3.5 0 0 1 17 18z"/>',
  sparkle:'<path d="M12 4.5l1.7 4.3 4.3 1.7-4.3 1.7L12 16.5l-1.7-4.3L6 10.5l4.3-1.7z"/>',
  folder:'<path d="M3.5 7.5A2 2 0 0 1 5.5 5.5h3l2 2h8a2 2 0 0 1 2 2v7a2 2 0 0 1-2 2h-13a2 2 0 0 1-2-2z"/>'
};
const ic = (n, cls = '') => `<svg class="ic ${cls}" viewBox="0 0 24 24" aria-hidden="true">${ICONS[n] || ''}</svg>`;

/* ============================================================
   Dados de exemplo — ilustrativos, nada persistido
   ============================================================ */
const COVER = {
  gsv:'#6E3A2C', torto:'#2F4A3E', bras:'#3B4256', hora:'#6B5330',
  cortico:'#4A3B52', quarto:'#5A4632', vidas:'#31424A', poncia:'#6D3B3B'
};

const books = [
  { id:'gsv', title:'Grande Sertão: Veredas', author:'João Guimarães Rosa', year:1956,
    status:'lendo', libs:['Clássicos','Devagar'],
    file:{kind:'epub', size:'2,4 MB'},
    rating:{narrativa:8, fluidez:7.5, ideia:9, impacto:8},
    comment:'A travessia pede pausa. Volto sempre.',
    point:{chapter:'Capítulo 3 · Travessia', sec:762, total:30000},
    history:[{when:'começou em 12 de outubro', note:'releitura'}]
  },
  { id:'torto', title:'Torto Arado', author:'Itamar Vieira Junior', year:2019,
    status:'concluido', libs:['Contemporâneos'],
    file:{kind:'epub', size:'1,8 MB'},
    rating:{narrativa:9, fluidez:8, ideia:9, impacto:10},
    comment:'', point:null, history:[{when:'concluído em 3 de setembro', note:''}]
  },
  { id:'bras', title:'Memórias Póstumas de Brás Cubas', author:'Machado de Assis', year:1881,
    status:'concluido', libs:['Clássicos'],
    file:{kind:'epub', size:'1,1 MB'},
    rating:{narrativa:8, fluidez:7, ideia:8, impacto:7},
    comment:'', point:null, history:[{when:'concluído em 2025', note:'leitura fora do app'}]
  },
  { id:'hora', title:'A Hora da Estrela', author:'Clarice Lispector', year:1977,
    status:'quero ler', libs:['Contemporâneos'],
    file:{kind:'epub', size:'640 KB'},
    rating:{}, comment:'', point:null, history:[]
  },
  { id:'cortico', title:'O Cortiço', author:'Aluísio Azevedo', year:1890,
    status:'pausado', libs:['Clássicos'],
    file:{kind:'pdf', size:'3,2 MB'},
    rating:{narrativa:7, fluidez:6, ideia:7, impacto:6},
    comment:'', point:{chapter:'Capítulo 9', sec:4210, total:18000},
    history:[{when:'começou em 2 de agosto', note:''}]
  },
  { id:'quarto', title:'Quarto de Despejo', author:'Carolina Maria de Jesus', year:1960,
    status:'quero ler', libs:[],
    file:null, rating:{}, comment:'', point:null, history:[]
  },
  { id:'vidas', title:'Vidas Secas', author:'Graciliano Ramos', year:1938,
    status:'abandonado', libs:['Devagar'],
    file:{kind:'epub', size:'820 KB'},
    rating:{narrativa:6, fluidez:5, ideia:7, impacto:6},
    comment:'', point:null, history:[{when:'abandonado em julho', note:''}]
  },
  { id:'poncia', title:'Ponciá Vicêncio', author:'Conceição Evaristo', year:2003,
    status:'concluido', libs:['Contemporâneos'],
    file:null,
    rating:{narrativa:9, fluidez:8, ideia:8, impacto:9},
    comment:'Li em papel, fora do app.', point:null,
    history:[{when:'concluído em 2024', note:'leitura fora do app'}]
  }
];

const libraries = [
  { name:'Clássicos', n:3 },
  { name:'Contemporâneos', n:3 },
  { name:'Devagar', n:2 },
  { name:'Para o carro', n:2 }
];

const recs = [
  { id:'r1', title:'Ponciá Vicêncio', author:'Conceição Evaristo', year:2003, cover:'#6D3B3B',
    kind:'proxima', state:'new',
    sinopse:'Uma mulher atravessa a vida carregando o nome e a história da família.',
    porque:'Narrativa curta, em primeira pessoa, sobre memória — perto do que você marcou em Ideia e Impacto.',
    tags:[['Edição em português (Brasil) verificada','ok'],['Sem spoilers','']] },
  { id:'r2', title:'Quarto de Despejo', author:'Carolina Maria de Jesus', year:1960, cover:'#5A4632',
    kind:'proxima', state:'new',
    sinopse:'O diário de uma catadora na cidade de São Paulo, escrito entre 1955 e 1960.',
    porque:'Você pediu algo curto e direto; o diário avança em cenas curtas, boa leitura de ônibus.',
    tags:[['Edição em português (Brasil) verificada','ok']] },
  { id:'r3', title:'Angústia', author:'Graciliano Ramos', year:1936, cover:'#31424A',
    kind:'proxima', state:'new',
    sinopse:'Um funcionário público narra, em primeira pessoa, o que não consegue dizer em voz alta.',
    porque:'Primeira pessoa e memória, como em Torto Arado, mas com outro ritmo de frase.',
    tags:[['Edição em português (Brasil) verificada','ok']] },
  { id:'r4', title:'Um Defeito de Cor', author:'Ana Maria Gonçalves', year:2006, cover:'#6E3A2C',
    kind:'ampliar', state:'new',
    sinopse:'Uma mulher reconstitui a própria vida entre a África e o Brasil do século XIX.',
    porque:'Para ampliar: narrativa longa e histórica, fora do que você costuma escolher.',
    tags:[['Edição em português (Brasil) verificada','ok'],['Longo','']] },
  { id:'r5', title:'A Paixão Segundo G.H.', author:'Clarice Lispector', year:1964, cover:'#4A3B52',
    kind:'ampliar', state:'new',
    sinopse:'Uma mulher entra no quarto da empregada e sai de lá com a percepção revirada.',
    porque:'Para ampliar: fluxo de consciência, mais exigente que suas últimas leituras.',
    tags:[['Edição em português (Brasil) verificada','ok'],['Idioma a confirmar','warn']] }
];

const CRITERIA = [
  ['narrativa','Narrativa','construção e condução da história'],
  ['fluidez','Fluidez','ritmo com que a leitura avança'],
  ['ideia','Ideia','interesse e originalidade dos temas'],
  ['impacto','Impacto','o quanto o livro marcou']
];

/* ============================================================
   Estado — memória apenas
   ============================================================ */
const app = {
  variant:'A',
  stack:[{ screen:'home' }],
  theme:'papel', scale:'1', reduce:false,
  net:true, voice:true, pdfScan:false, failNext:false,
  sheet:null, sheetOpener:null, toast:null,
  playing:false, now:'gsv', speed:1.15, voiceName:'Alex',
  draft:{}, done:new Set(), recs:recs.map(r => ({ ...r })),
  recList:null, recsMade:false,
  failAt:null, tick:null
};

const $ = s => document.querySelector(s);
const bookById = id => books.find(b => b.id === id);
const TABS = {
  A:[['home','Início','home'],['acervo','Acervo','shelf'],['descobrir','Descobrir','compass'],['perfil','Perfil','user']],
  B:[],
  C:[['home','Estante','shelf'],['descobrir','Descobrir','compass'],['perfil','Perfil','user']]
};
const TITLES = {
  home:'Início', acervo:'Acervo', descobrir:'Descobrir', perfil:'Perfil',
  livro:'', cadastro:'Cadastrar livro', avaliar:'Avaliação', lista:'Recomendações',
  leitor:'Narração', onboarding:'', bibliotecas:'Bibliotecas', ajustes:'Ajustes',
  conversa:'Conversar com a IA', escolher:'O que ler agora', historico:'Histórico de leituras'
};
const isRoot = s => ['home','acervo','descobrir','perfil'].includes(s);

function nota(r){
  const vals = Object.values(r || {}).filter(v => typeof v === 'number');
  if (!vals.length) return { n:null, count:0, txt:'sem avaliação' };
  const m = vals.reduce((a,b) => a + b, 0) / vals.length;
  const rounded = Math.floor(m * 10 + 0.5 + 1e-9) / 10;
  const num = rounded.toLocaleString('pt-BR', { minimumFractionDigits:1, maximumFractionDigits:1 });
  return { n:rounded, count:vals.length, txt:`${num} · ${vals.length}/4 critérios` };
}
const fmtTime = s => {
  const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60);
  return h ? `${h}h${String(m).padStart(2,'0')}` : `${m}:${String(s % 60).padStart(2,'0')}`;
};
const pct = b => b.point ? Math.min(100, Math.round(b.point.sec / b.point.total * 100)) : 0;
const STATUS = { 'quero ler':'Quero ler', 'lendo':'Lendo', 'pausado':'Pausado', 'concluido':'Concluído', 'abandonado':'Abandonado' };

function cover(b, size = 'md'){
  return `<div class="cover ${size}" style="--c:${COVER[b.id] || '#6E3A2C'}" role="img" aria-label="Capa de ${b.title}">
    <span class="ct">${b.title}</span><span class="ca">${b.author.split(' ').slice(-1)[0]}</span>
  </div>`;
}
