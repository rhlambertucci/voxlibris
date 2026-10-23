
/* ============================================================
   Cadastro — três passos no mesmo lugar
   ============================================================ */
const RESULTS = [
  { title:'Torto Arado', author:'Itamar Vieira Junior', year:2019, publisher:'Todavia', dup:'torto' },
  { title:'Salvar o Fogo', author:'Itamar Vieira Junior', year:2023, publisher:'Todavia' },
  { title:'O Avesso da Pele', author:'Jeferson Tenório', year:2020, publisher:'Companhia das Letras' }
];

function cadastro(){
  const d = app.draft;
  const step = d.step || 1;

  if (step === 1){
    return `<div class="pad">
      <h1 class="h1">Cadastrar livro</h1>
      <p class="lead">Busque na internet para trazer capa e dados. Sem conexão, o cadastro manual continua valendo.</p>
      <div class="field-block">
        <label class="label" for="q">Título ou autor</label>
        <input class="field" id="q" value="${d.q || ''}" placeholder="Ex.: Torto Arado" autocomplete="off">
      </div>
      <button class="btn primary wide" data-act="buscar"${app.net ? '' : ' disabled'}>${ic('search','sm')} Buscar na internet</button>
      ${!app.net ? `<div class="note warn" style="margin-top:14px">${ic('wifi','sm')}<div>
        <strong>Sem internet</strong>Você pode cadastrar só com título e autor. Capa e sinopse ficam para depois, e nada do que você já corrigiu é substituído.</div></div>` : ''}

      ${d.results ? `<h2 class="h2">Correspondências</h2>
        <p class="small muted" style="margin-top:-4px">Escolha uma para revisar. Nada é salvo ainda.</p>
        ${d.results.map((r,i) => `<button class="row" data-act="usar-resultado" data-idx="${i}">
          <span class="row-main"><span class="row-title">${r.title}</span>
          <span class="row-sub">${r.author} · ${r.year} · ${r.publisher}</span>
          ${r.dup ? '<span class="row-sub" style="color:var(--warn);margin-top:4px">Já existe um cadastro parecido</span>' : ''}</span>
          <span class="row-end">${ic('right','sm')}</span>
        </button>`).join('')}` : ''}

      <div style="display:flex;align-items:center;gap:12px;margin:26px 0 18px">
        <span style="flex:1;height:1px;background:var(--rule)"></span>
        <span class="tiny muted">ou</span>
        <span style="flex:1;height:1px;background:var(--rule)"></span>
      </div>
      <button class="btn wide" data-act="manual">Cadastrar manualmente</button>
    </div>`;
  }

  if (step === 2){
    return `<div class="pad">
      <h1 class="h1">Dados do livro</h1>
      <p class="lead">Revise o que veio da busca. Tudo pode ser corrigido depois.</p>
      ${d.dupWarning ? `<div class="note warn" style="margin-bottom:16px">${ic('alert','sm')}<div>
        <strong>Possível duplicata</strong>“${d.title}” já está no acervo. Você decide se cadastra de novo.</div></div>` : ''}
      <div class="field-block"><label class="label" for="f-title">Título</label>
        <input class="field" id="f-title" value="${d.title || ''}"></div>
      <div class="field-block"><label class="label" for="f-author">Autor</label>
        <input class="field" id="f-author" value="${d.author || ''}" placeholder="Autor desconhecido"></div>
      <div class="field-block"><label class="label" for="f-year">Ano (opcional)</label>
        <input class="field" id="f-year" value="${d.year || ''}" inputmode="numeric"></div>

      <h2 class="h2">Arquivo para leitura</h2>
      ${d.file ? `<div class="card" style="display:flex;gap:12px;align-items:center">
          ${ic('book','sm')}
          <div style="flex:1"><p class="row-title" style="font-size:.9em">${d.file.kind.toUpperCase()} · ${d.file.size}</p>
          <p class="row-sub">${d.file.kind === 'pdf' ? 'PDF com texto' : 'EPUB'}</p></div>
          <button class="btn sm" data-act="sheet" data-kind="arquivo">Trocar</button>
        </div>`
        : `<p class="small muted" style="margin:0 0 12px">Opcional. Um livro sem arquivo continua no acervo, pode ser avaliado e entra nas recomendações.</p>
          <div class="btn-row">
            <button class="btn" data-act="sheet" data-kind="arquivo">Importar EPUB ou PDF</button>
            <button class="btn ghost" data-act="sem-arquivo">Agora não</button>
          </div>`}

      ${d.error === 'incompativel' ? `<div class="note danger" style="margin-top:14px">${ic('alert','sm')}<div>
        <strong>Este PDF não tem texto</strong>Parece digitalizado (imagem de página). Dá para guardar o cadastro, mas não para narrar.
        <div class="btn-row" style="margin-top:12px">
          <button class="btn sm" data-act="sheet" data-kind="arquivo">Escolher outro arquivo</button>
          <button class="btn sm ghost" data-act="sem-arquivo">Cadastrar sem arquivo</button>
        </div></div></div>` : ''}

      <button class="btn primary wide" style="margin-top:24px" data-act="cadastro-passo3">Continuar</button>
    </div>`;
  }

  return `<div class="pad">
    <h1 class="h1">Onde guardar</h1>
    <p class="lead">${d.title || 'Este livro'} entra no acervo. As bibliotecas são opcionais e não mudam a avaliação.</p>

    <h2 class="h2" style="margin-top:8px">Bibliotecas</h2>
    <div style="display:flex;gap:8px;flex-wrap:wrap">
      ${libraries.map(l => `<button class="chip" data-act="draft-lib" data-id="${l.name}" aria-pressed="${d.libs.includes(l.name)}">${l.name}</button>`).join('')}
      <button class="chip" data-act="sheet" data-kind="nova-biblioteca">${ic('plus','sm')} Nova</button>
    </div>

    <h2 class="h2">Estado de leitura</h2>
    <div style="display:flex;gap:8px;flex-wrap:wrap">
      ${Object.entries(STATUS).map(([k,l]) => `<button class="chip" data-act="draft-status" data-id="${k}" aria-pressed="${d.status===k}">${l}</button>`).join('')}
    </div>

    <div class="note" style="margin-top:24px">${ic('check','sm')}<div>
      <strong>${d.title || 'Livro'} · ${d.author || 'autor desconhecido'}</strong>
      ${d.file ? 'Com arquivo ' + d.file.kind.toUpperCase() : 'Sem arquivo'} · ${STATUS[d.status]}</div></div>

    <button class="btn primary wide" style="margin-top:18px" data-act="salvar-livro">Salvar no acervo</button>
  </div>`;
}

/* ============================================================
   Avaliação
   ============================================================ */
function avaliar(cur){
  const b = bookById(cur.id);
  const n = nota(b.rating);
  return `<div class="pad">
    <h1 class="h1">Avaliar</h1>
    <p class="lead">${b.title} · ${STATUS[b.status]}. Cada critério é opcional: vazio não é zero.</p>

    <div class="card" style="padding:4px 16px">
      ${CRITERIA.map(([key,name,desc]) => {
        const v = b.rating[key];
        return `<div class="rate-row">
          <div class="rate-name">${name}<span class="tiny muted" style="display:block;font-weight:400">${desc}</span></div>
          <input type="range" min="0" max="10" step="0.5" value="${v === undefined ? 0 : v}"
            data-crit="${key}" aria-label="${name}: ${v === undefined ? 'sem nota' : v.toLocaleString('pt-BR')}"
            aria-valuetext="${v === undefined ? 'sem nota' : v.toLocaleString('pt-BR')}">
          <output class="rate-val" data-out="${key}">${v === undefined ? '—' : v.toLocaleString('pt-BR')}</output>
          <button class="iconbtn" style="width:44px;height:44px" data-act="limpar-criterio" data-id="${key}"
            aria-label="Limpar nota de ${name}"${v === undefined ? ' disabled' : ''}>${ic('close','sm')}</button>
        </div>`;
      }).join('')}
    </div>

    <div class="nota" id="nota-live" aria-live="polite" style="margin-top:14px">
      <b>${n.n === null ? '—' : n.n.toLocaleString('pt-BR',{minimumFractionDigits:1,maximumFractionDigits:1})}</b>
      <span id="nota-sub">${n.n === null ? 'sem avaliação' : `${n.count}/4 critérios preenchidos`}</span>
    </div>
    <p class="tiny muted" style="margin:8px 0 20px">Média apenas dos critérios preenchidos, todos com o mesmo peso.</p>

    <label class="label" for="comentario">Comentário (opcional)</label>
    <textarea class="field" id="comentario" placeholder="O que ficou com você?">${b.comment || ''}</textarea>

    <button class="btn primary wide" style="margin-top:18px" data-act="salvar-avaliacao" data-id="${b.id}">Salvar avaliação</button>
  </div>`;
}

/* ============================================================
   Recomendações
   ============================================================ */
function descobrir(){
  if (!app.recsMade){
    return `<div class="pad">
      <h1 class="h1">Descobrir</h1>
      <p class="lead">Cinco sugestões por pedido: três próximas do seu gosto e duas para ampliar. Só quando você pedir.</p>
      ${!app.net ? `<div class="note warn" style="margin-bottom:18px">${ic('wifi','sm')}<div>
        <strong>Sem internet</strong>Gerar uma lista precisa de conexão. Sua última lista, se houver, continua disponível.</div></div>` : ''}
      <h2 class="h2" style="margin-top:8px">Contexto deste pedido</h2>
      <div style="display:flex;gap:8px;flex-wrap:wrap">
        ${['Algo curto','Para o carro','Parecido com Torto Arado','Sem terror','Sem spoilers'].map(t =>
          `<button class="chip" data-act="ctx" data-id="${t}" aria-pressed="${(app.draft.ctx||[]).includes(t)}">${t}</button>`).join('')}
      </div>
      <div class="note" style="margin-top:22px">${ic('sparkle','sm')}<div>
        <strong>O que será enviado</strong>Seu perfil e os dados deste pedido. Nunca o texto dos livros. Estimativa de custo antes de enviar.</div></div>
      <button class="btn primary wide" style="margin-top:16px" data-act="pedir"${app.net ? '' : ' disabled'}>Pedir 5 sugestões</button>
      <button class="btn ghost wide" style="margin-top:8px" data-act="toast" data-msg="Listas anteriores ficam no histórico">Ver listas anteriores</button>
    </div>`;
  }

  const newOnes = app.recs.filter(r => r.state === 'new');
  const saved = app.recs.filter(r => r.state === 'saved');
  const later = app.recs.filter(r => r.state === 'later');
  return `<div class="pad">
    <h1 class="h1">Cinco sugestões</h1>
    <p class="lead">3 próximas do seu gosto · 2 para ampliar repertório. Apresentação sem spoilers.</p>
    ${!app.net ? `<div class="note" style="margin-bottom:16px">${ic('cloud','sm')}<div>
      <strong>Sem internet</strong>Esta lista foi gerada antes e continua aqui. Pedir outra exige conexão.</div></div>` : ''}

    ${newOnes.length ? newOnes.map(recCard).join('') : `<p class="small muted">Todas as sugestões desta lista já foram respondidas.</p>`}

    ${later.length ? `<h2 class="h2">Adiadas (${later.length})</h2>
      <p class="tiny muted" style="margin-top:-4px">“Agora não” não quer dizer desinteresse. Ficam recuperáveis.</p>
      ${later.map(r => `<div class="card" style="display:flex;gap:12px;align-items:center;margin-bottom:10px">
        ${cover(r,'sm')}<div style="flex:1"><p class="row-title" style="font-size:.9em">${r.title}</p>
        <p class="row-sub">${r.author}</p></div>
        <button class="btn sm" data-act="rec-voltar" data-id="${r.id}">Reconsiderar</button></div>`).join('')}` : ''}

    ${saved.length ? `<h2 class="h2">No acervo</h2>
      ${saved.map(r => `<p class="small" style="margin:0 0 6px">${r.title} <span class="muted">· quero ler</span></p>`).join('')}` : ''}

    <button class="btn wide" style="margin-top:22px" data-act="nova-lista">Pedir outra lista</button>
    <button class="btn ghost wide" style="margin-top:6px" data-act="go" data-screen="perfil">Ajustar meu perfil</button>
  </div>`;
}

function recCard(r){
  return `<article class="card" style="margin-bottom:12px;padding:16px">
    <div style="display:flex;gap:12px">
      ${cover(r,'sm')}
      <div style="flex:1;min-width:0">
        <p class="row-title">${r.title}</p>
        <p class="row-sub">${r.author} · ${r.year}</p>
        <p class="small" style="margin:10px 0 8px;line-height:1.45">${r.sinopse}</p>
        <p class="tiny" style="margin:0;color:var(--muted);line-height:1.45"><b style="color:var(--ink)">Por que esta:</b> ${r.porque}</p>
        <div style="display:flex;gap:6px;flex-wrap:wrap;margin-top:10px">
          ${r.tags.map(([t,k]) => `<span class="tag ${k}">${t}</span>`).join('')}
        </div>
      </div>
    </div>
    <div class="btn-row" style="margin-top:14px">
      <button class="btn sm primary" data-act="sheet" data-kind="rec-libs" data-id="${r.id}">Quero ler</button>
      <button class="btn sm" data-act="rec-agora-nao" data-id="${r.id}">Agora não</button>
      <button class="iconbtn" style="width:38px;height:38px" data-act="sheet" data-kind="rec-mais" data-id="${r.id}" aria-label="Mais opções para ${r.title}">${ic('more','sm')}</button>
    </div>
  </article>`;
}

/* ============================================================
   Leitor
   ============================================================ */
function leitor(){
  const b = bookById(app.now);
  const p = b.point || { chapter:'Início', sec:0, total:30000 };
  const voiceMissing = app.voiceName === 'Alex' && !app.voice;
  const falhou = app.failAt !== null;
  return `<div class="pad">
    <h1 class="h1" style="font-size:1.25em;text-align:center;margin-top:4px">${b.title}</h1>
    <p class="meta" style="text-align:center;margin:0 0 22px">${p.chapter} · narração local</p>

    <div class="progress"><i style="width:${pct({point:p})}%"></i></div>
    <div style="display:flex;justify-content:space-between;margin-top:8px" class="meta">
      <span id="ptime">${fmtTime(p.sec)}</span><span>${fmtTime(p.total)}</span>
    </div>

    ${voiceMissing ? `<div class="note warn" style="margin-top:18px">${ic('download','sm')}<div>
      <strong>Alex ainda não está neste aparelho</strong>Baixe a voz uma vez, de preferência no Wi-Fi. A narração funciona offline depois disso.
      <div class="btn-row" style="margin-top:12px">
        <button class="btn sm" data-act="baixar-voz"${app.net ? '' : ' disabled'}>Baixar Alex</button>
        <button class="btn sm ghost" data-act="usar-santa">Usar Santa agora</button>
      </div>
      ${!app.net ? '<p class="tiny muted" style="margin:8px 0 0">Sem internet: o download fica para quando houver conexão.</p>' : ''}
    </div></div>` : ''}

    ${falhou ? `<div class="note danger" style="margin-top:18px">${ic('alert','sm')}<div>
      <strong>A narração parou em ${fmtTime(app.failAt)}</strong>O ponto de leitura foi salvo. Nada foi perdido.
      <div class="btn-row" style="margin-top:12px">
        <button class="btn sm" data-act="retomar">Retomar daqui</button>
      </div></div></div>` : ''}

    <div class="player-controls" style="margin:30px 0">
      <button class="sbtn" data-act="pular" data-id="-15" aria-label="Voltar 15 segundos">${ic('back15')}</button>
      <button class="pbtn lg" data-act="play" aria-label="${app.playing ? 'Pausar' : 'Iniciar'} narração"${voiceMissing ? ' disabled' : ''}>
        ${app.playing ? ic('pause') : ic('play')}
      </button>
      <button class="sbtn" data-act="pular" data-id="15" aria-label="Avançar 15 segundos">${ic('fwd15')}</button>
    </div>

    <div class="player-big">
      <div>
        <p class="label" style="display:flex;justify-content:space-between">
          <span>Voz</span><span class="tiny muted" style="font-weight:500">${voiceMissing ? 'Alex indisponível' : 'preferida: Alex'}</span></p>
        <div class="seg-voice">
          ${[['Alex','natural'],['Santa','mais grave'],['Dora','feminina']].map(([v,d]) =>
            `<button data-act="voz" data-id="${v}" aria-pressed="${app.voiceName===v}">${v}<small>${v==='Alex' && !app.voice ? 'não instalada' : d}</small></button>`).join('')}
        </div>
        <button class="btn ghost" style="padding:0;margin-top:8px;font-size:.82em" data-act="toast" data-msg="Amostra de voz reproduzida">Ouvir amostra</button>
      </div>

      <div>
        <p class="label">Velocidade</p>
        <div class="speed">
          <input type="range" id="speed" min="0.9" max="2" step="0.05" value="${app.speed}"
            aria-label="Velocidade da narração" aria-valuetext="${app.speed.toLocaleString('pt-BR')} vezes">
          <output id="speed-out">${app.speed.toLocaleString('pt-BR',{minimumFractionDigits:2})}×</output>
        </div>
        <p class="tiny muted" style="margin:6px 0 0">Preferência em 1,15×. O ajuste vai até 2×.</p>
      </div>

      <div>
        <p class="label">Ponto de leitura</p>
        <input type="range" id="ponto" min="0" max="${p.total}" step="30" value="${p.sec}"
          aria-label="Ponto de leitura" aria-valuetext="${fmtTime(p.sec)} de ${fmtTime(p.total)}" style="width:100%">
        <div style="display:flex;justify-content:space-between;margin-top:6px" class="meta">
          <span>${p.chapter}</span><span>${fmtTime(p.total)}</span>
        </div>
      </div>
    </div>

    <div class="btn-row" style="margin-top:24px">
      <button class="btn" data-act="go" data-screen="livro" data-id="${b.id}">Ver livro</button>
      <button class="btn" data-act="go" data-screen="ajustes">Ajustes</button>
    </div>
    <p class="tiny muted" style="margin-top:16px;text-align:center">A narração continua com a tela apagada e sai pelo Bluetooth do carro.</p>
  </div>`;
}

/* ============================================================
   Escolher leitura, perfil, conversa
   ============================================================ */
function escolher(){
  const cands = [bookById('cortico'), bookById('hora'), bookById('quarto')];
  return `<div class="pad">
    <h1 class="h1">O que ler agora</h1>
    <p class="lead">Do seu acervo, não do catálogo. Releitura só aparece se você pedir.</p>
    <button class="row" data-act="go" data-screen="leitor">
      ${cover(bookById('gsv'),'sm')}
      <span class="row-main"><span class="row-title">Continuar Grande Sertão</span>
      <span class="row-sub">${fmtTime(bookById('gsv').point.sec)} de ${fmtTime(bookById('gsv').point.total)}</span></span>
      <span class="row-end">${ic('play','sm')}</span>
    </button>
    <h2 class="h2">Começar outro</h2>
    ${cands.map(b => `<button class="row" data-act="go" data-screen="livro" data-id="${b.id}">
      ${cover(b,'sm')}
      <span class="row-main"><span class="row-title">${b.title}</span>
      <span class="row-sub">${STATUS[b.status]}${b.point ? ' · parou em ' + fmtTime(b.point.sec) : ' · ainda não aberto'}</span></span>
      <span class="row-end">${ic('right','sm')}</span>
    </button>`).join('')}
    <div class="note" style="margin-top:18px">${ic('sparkle','sm')}<div>
      <strong>Por que estes</strong>Quero ler e pausados do seu acervo. Sem análise do perfil e sem internet.</div></div>
  </div>`;
}

function perfil(){
  return `<div class="pad">
    <h1 class="h1">Perfil do leitor</h1>
    <p class="lead">Preferências declaradas valem mais que as inferidas. A IA não altera suas notas.</p>

    <h2 class="h2" style="margin-top:8px">Declaradas</h2>
    <div style="display:flex;gap:8px;flex-wrap:wrap">
      ${['Literatura brasileira','Memória e testemunho','Narrativa em primeira pessoa'].map(t => `<span class="chip plain">${t}</span>`).join('')}
      <button class="chip" data-act="toast" data-msg="Edição de preferências declaradas">Editar</button>
    </div>

    <h2 class="h2">Inferidas pela IA</h2>
    <div class="card" style="padding:4px 16px">
      ${[['Gosta de narração em primeira pessoa','3 avaliações',true],
         ['Prefere capítulos curtos','2 leituras concluídas',true],
         ['Evita fantasia épica','1 abandono — não é rejeição ao gênero',false]].map(([t,src,on]) =>
        `<div class="row" style="cursor:default">
          <span class="row-main"><span class="row-title" style="font-weight:500">${t}</span>
          <span class="row-sub">${src}</span></span>
          <button class="chip" data-act="toast" data-msg="${on ? 'Inferência recusada e removida' : 'Inferência aceita no perfil'}">${on ? 'Recusar' : 'Aceitar'}</button>
        </div>`).join('')}
    </div>

    <h2 class="h2">Conversar</h2>
    <button class="row" data-act="go" data-screen="conversa">
      <span class="row-end">${ic('sparkle','sm')}</span>
      <span class="row-main"><span class="row-title">Amadurecer o perfil com a IA</span>
      <span class="row-sub">Perguntas opcionais, uma por vez</span></span>
      <span class="row-end">${ic('right','sm')}</span>
    </button>

    <h2 class="h2">Seus dados</h2>
    <button class="row" data-act="go" data-screen="ajustes">
      <span class="row-end">${ic('lock','sm')}</span>
      <span class="row-main"><span class="row-title">Backup, espaço e credencial</span>
      <span class="row-sub">Tudo fica no aparelho</span></span>
      <span class="row-end">${ic('right','sm')}</span>
    </button>
    <button class="row" data-act="go" data-screen="onboarding">
      <span class="row-main"><span class="row-title">Refazer a apresentação</span>
      <span class="row-sub">Preserva acervo, avaliações e histórico</span></span>
      <span class="row-end">${ic('right','sm')}</span>
    </button>
  </div>`;
}

function conversa(){
  return `<div class="pad">
    <h1 class="h1">Conversar</h1>
    <p class="lead">A IA pergunta, você responde se quiser. Nada muda no perfil sem sua revisão.</p>
    ${!app.net ? `<div class="note warn" style="margin-bottom:16px">${ic('wifi','sm')}<div>
      <strong>Sem internet</strong>A conversa fica para quando houver conexão. O perfil continua como está.</div></div>` : ''}
    <div class="card" style="background:var(--surface-2);margin-bottom:12px">
      <p class="small" style="margin:0;line-height:1.5">Você marcou <em>Impacto</em> alto em Torto Arado e abandonou Vidas Secas.
      O que pesou nos dois casos?</p>
    </div>
    <div class="card" style="margin-left:32px;margin-bottom:12px">
      <p class="small" style="margin:0;line-height:1.5">Em Torto Arado me importei com as irmãs. Em Vidas Secas a seca me cansou.</p>
    </div>
    <div class="card" style="background:var(--surface-2)">
      <p class="tiny" style="margin:0 0 6px;color:var(--muted);font-weight:600">PROPOSTA DE PREFERÊNCIA</p>
      <p class="small" style="margin:0 0 12px;line-height:1.5">“Prefere livros com personagens femininas centrais.”</p>
      <div class="btn-row">
        <button class="btn sm" data-act="toast" data-msg="Preferência aceita no perfil">Aceitar</button>
        <button class="btn sm" data-act="toast" data-msg="Proposta recusada; não volta sozinha">Recusar</button>
        <button class="btn sm ghost" data-act="toast" data-msg="Proposta guardada para depois">Depois</button>
      </div>
    </div>
    <div style="display:flex;gap:8px;margin-top:20px">
      <input class="field" placeholder="Escreva ou pule" aria-label="Sua resposta">
      <button class="btn primary" data-act="toast" data-msg="Resposta enviada">Enviar</button>
    </div>
    <p class="tiny muted" style="margin-top:14px">Pular não muda nada. Encerrar mantém o que já foi aceito.</p>
  </div>`;
}

/* ============================================================
   Primeiro uso
   ============================================================ */
function onboarding(cur){
  const step = cur.step || 1;
  const total = 3;
  if (step === 1){
    return `<div class="pad" style="padding-top:26px">
      <p style="font-family:var(--serif);font-size:1.5em;letter-spacing:-.02em;margin:0 0 40px">VoxLibris</p>
      <h1 class="h1">O que você gosta de ler?</h1>
      <p class="lead">Sem conta e sem login. Isso fica só no seu aparelho e você pode mudar depois.</p>
      <label class="label" for="gosto">Gostos, temas, livros ou autores</label>
      <textarea class="field" id="gosto" placeholder="Ex.: literatura brasileira, memória, Clarice Lispector">${app.draft.gosto || ''}</textarea>
      <div style="display:flex;gap:8px;flex-wrap:wrap;margin-top:12px">
        ${['Literatura brasileira','Ficção histórica','Contos'].map(t =>
          `<button class="chip" data-act="gosto-chip" data-id="${t}">${ic('plus','sm')} ${t}</button>`).join('')}
      </div>
      <div class="btn-row" style="margin-top:34px">
        <button class="btn primary" data-act="onb-next">Continuar</button>
        <button class="btn ghost" data-act="onb-pular">Pular</button>
      </div>
      <p class="tiny muted" style="margin-top:10px">Passo ${step} de ${total}</p>
    </div>`;
  }
  if (step === 2){
    return `<div class="pad" style="padding-top:26px">
      <p style="font-family:var(--serif);font-size:1.5em;letter-spacing:-.02em;margin:0 0 40px">VoxLibris</p>
      <h1 class="h1">Algo que você evita?</h1>
      <p class="lead">Restrições explícitas são sempre respeitadas nas recomendações.</p>
      <label class="label" for="evita">Temas, gêneros ou autores</label>
      <textarea class="field" id="evita" placeholder="Ex.: terror explícito">${app.draft.evita || ''}</textarea>
      <div class="btn-row" style="margin-top:34px">
        <button class="btn primary" data-act="onb-next">Continuar</button>
        <button class="btn ghost" data-act="onb-pular">Nada a declarar</button>
      </div>
      <p class="tiny muted" style="margin-top:10px">Passo ${step} de ${total}</p>
    </div>`;
  }
  return `<div class="pad" style="padding-top:26px">
    <p style="font-family:var(--serif);font-size:1.5em;letter-spacing:-.02em;margin:0 0 40px">VoxLibris</p>
    <h1 class="h1">Quer afinar o perfil com a IA?</h1>
    <p class="lead">Uma conversa curta, opcional. Você pode pular perguntas e encerrar quando quiser. Precisa de internet.</p>
    <div class="card" style="margin-bottom:18px">
      <p class="small" style="margin:0;line-height:1.5">Suas preferências declaradas ficam separadas das inferidas, e cada interpretação passa pela sua revisão.</p>
    </div>
    <button class="btn primary wide" data-act="onb-conversar"${app.net ? '' : ' disabled'}>Conversar agora</button>
    <button class="btn wide" style="margin-top:10px" data-act="onb-fim">Agora não</button>
    ${!app.net ? '<p class="tiny muted" style="margin-top:10px">Sem internet: siga sem a conversa.</p>' : ''}
    <p class="tiny muted" style="margin-top:10px">Passo ${step} de ${total}</p>
  </div>`;
}

/* ============================================================
   Ajustes
   ============================================================ */
function ajustes(){
  return `<div class="pad">
    <h1 class="h1">Ajustes</h1>
    <p class="lead">Acervo, leitura e perfil ficam no aparelho. Nada de sincronização nesta versão.</p>

    <h2 class="h2" style="margin-top:8px">Espaço</h2>
    <div class="card" style="padding:4px 16px">
      ${[['Arquivos dos livros','42,6 MB'],['Vozes e modelos','310,4 MB'],['Dados temporários','12,1 MB']].map(([k,v]) =>
        `<div class="row" style="cursor:default"><span class="row-main"><span class="row-title" style="font-weight:500">${k}</span></span>
        <span class="row-end"><span class="meta">${v}</span></span></div>`).join('')}
    </div>
    <p class="tiny muted" style="margin-top:8px">Remover uma voz exige baixá-la de novo. Arquivos de livro nunca são apagados sozinhos.</p>

    <h2 class="h2">Backup</h2>
    <button class="row" data-act="toast" data-msg="Backup protegido por senha, incluindo EPUB e PDF">
      <span class="row-end">${ic('download','sm')}</span>
      <span class="row-main"><span class="row-title">Exportar backup</span>
      <span class="row-sub">Última exportação há 6 dias</span></span>
      <span class="row-end">${ic('right','sm')}</span>
    </button>
    <button class="row" data-act="toast" data-msg="Restauração pede confirmação e preserva cópia atual">
      <span class="row-end">${ic('lock','sm')}</span>
      <span class="row-main"><span class="row-title">Restaurar backup</span>
      <span class="row-sub">Substitui os dados atuais após confirmação</span></span>
      <span class="row-end">${ic('right','sm')}</span>
    </button>

    <h2 class="h2">Credencial de IA</h2>
    <div class="note">${ic('lock','sm')}<div>
      <strong>Nenhuma credencial configurada</strong>Recomendações e conversa ficam indisponíveis até você informar uma. Ela não entra no backup.</div></div>
    <button class="btn wide" style="margin-top:10px" data-act="toast" data-msg="Campo de credencial aberto">Adicionar credencial</button>

    <h2 class="h2">Acessibilidade</h2>
    <p class="small muted" style="margin-top:-4px">Tema, tamanho do texto e movimento estão no painel ao lado, fora do celular simulado.</p>
  </div>`;
}

const screens = {
  home: () => app.variant === 'A' ? homeA() : app.variant === 'B' ? homeB() : homeC(),
  acervo, bibliotecas, livro, cadastro, avaliar, descobrir, leitor, escolher,
  perfil, conversa, onboarding, ajustes
};
