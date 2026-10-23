
/* ============================================================
   Render
   ============================================================ */
function current(){ return app.stack[app.stack.length - 1]; }

function go(screen, params = {}){
  const cur = current();
  const c = $('#content');
  if (c) cur.scroll = c.scrollTop;
  if (screen === 'cadastro' && cur.screen !== 'cadastro'){
    app.draft = { step:1, libs:[], status:'quero ler', q:'', ctx:app.draft.ctx || [] };
  }
  app.stack.push({ screen, ...params });
  closeSheet(true);
  render({ scroll:false, focus:true });
}

function back(){
  if (app.stack.length > 1){
    app.stack.pop();
    closeSheet(true);
    render({ restore:true, focus:true });
  }
}

function root(tab){
  app.stack = [{ screen:tab }];
  closeSheet(true);
  render({ scroll:false, focus:true });
}

function render(opts = {}){
  const cur = current();
  const prev = $('#content');
  const keep = prev ? prev.scrollTop : 0;
  const focusSig = opts.keepFocus ? sigOf(document.activeElement) : null;

  $('#screen').innerHTML = view(cur);

  const c = $('#content');
  if (c){
    if (opts.restore && cur.scroll) c.scrollTop = cur.scroll;
    else if (opts.scroll === false) c.scrollTop = 0;
    else c.scrollTop = keep;
  }
  if (opts.focus){
    const h = c && c.querySelector('h1');
    if (h){ h.tabIndex = -1; h.focus({ preventScroll:true }); }
  }
  if (focusSig){
    const el = document.querySelector(focusSig);
    if (el) el.focus({ preventScroll:true });
  }
  syncLab();
}

function sigOf(el){
  if (!el || !el.dataset || !el.dataset.act) return null;
  const d = el.dataset;
  const parts = [`data-act="${d.act}"`];
  ['id','v','tab','step','idx','screen','kind'].forEach(k => {
    if (d[k] !== undefined) parts.push(`data-${k}="${d[k]}"`);
  });
  return `[${parts.join('][')}]`;
}

function view(cur){
  const body = screens[cur.screen] ? screens[cur.screen](cur) : '<div class="pad"><p>tela ausente</p></div>';
  const subnav = (app.variant === 'C' && isRoot(cur.screen))
    ? `<nav aria-label="Navegação principal" style="display:flex;gap:8px;padding:0 20px 10px">${[
        ['home','Estante'],['descobrir','Descobrir'],['perfil','Perfil']
      ].map(([k,l]) => `<button class="chip" data-act="tab" data-tab="${k}" aria-pressed="${cur.screen === k}">${l}</button>`).join('')}</nav>`
    : '';
  return [
    statusbar(),
    appbar(cur),
    subnav,
    `<div class="content" id="content">${body}</div>`,
    bottomChrome(cur),
    app.sheet ? sheetHTML() : '',
    app.toast ? toastHTML() : ''
  ].join('');
}

function statusbar(){
  return `<div class="statusbar" aria-hidden="true">
    <span class="time">21:14</span>
    <span class="right">
      ${app.net ? ic('wifi','sm') : `<span class="tiny" style="font-weight:600">sem rede</span>${ic('plane','sm')}`}
      <svg class="ic sm" viewBox="0 0 24 24"><rect x="3" y="8" width="15" height="8" rx="2"/><path d="M20.5 11v2"/></svg>
    </span>
  </div>`;
}

function appbar(cur){
  const root = isRoot(cur.screen);
  let left = '', right = '', title = TITLES[cur.screen] || '';
  if (cur.screen === 'livro') title = bookById(cur.id)?.title || '';
  if (cur.screen === 'onboarding') return '';
  if (!root){
    left = `<button class="iconbtn" data-act="back" aria-label="Voltar">${ic('back')}</button>`;
  } else if (app.variant === 'B'){
    left = `<button class="iconbtn" data-act="drawer" aria-label="Abrir menu de navegação">${ic('menu')}</button>`;
  }
  if (cur.screen === 'acervo') right = `<button class="iconbtn" data-act="go" data-screen="cadastro" aria-label="Cadastrar livro">${ic('plus')}</button>`;
  if (cur.screen === 'home' && app.variant !== 'A') title = 'VoxLibris';
  if (cur.screen === 'home' && app.variant === 'A') title = 'Início';
  if (cur.screen === 'descobrir') right = `<button class="iconbtn" data-act="go" data-screen="perfil" aria-label="Perfil do leitor">${ic('user')}</button>`;
  if (cur.screen === 'perfil') right = `<button class="iconbtn" data-act="go" data-screen="ajustes" aria-label="Ajustes">${ic('sliders')}</button>`;
  return `<header class="appbar">${left}<h2>${title}</h2>${right}</header>`;
}

function bottomChrome(cur){
  if (cur.screen === 'onboarding') return '';
  const parts = [];
  const showPlayer = app.now && cur.screen !== 'leitor';
  if (showPlayer) parts.push(playbar());
  if (isRoot(cur.screen)){
    if (app.variant === 'A') parts.push(tabbar('A'));
  }
  return parts.join('');
}

function tabbar(variant){
  const tabs = TABS[variant];
  return `<nav class="tabbar" aria-label="Navegação principal">${tabs.map(([key,label,icon]) => {
    const active = current().screen === key;
    return `<button class="tab" data-act="tab" data-tab="${key}"${active ? ' aria-current="page"' : ''}>
      ${ic(icon)}<span>${label}</span></button>`;
  }).join('')}</nav>`;
}

function playbar(){
  const b = bookById(app.now);
  if (!b) return '';
  return `<div class="playbar">
    <button class="pm" data-act="go" data-screen="leitor" aria-label="Abrir narração de ${b.title}">
      <p class="pt">${b.title}</p>
      <p class="ps">${b.point ? b.point.chapter + ' · ' + fmtTime(b.point.sec) : 'não iniciado'}</p>
    </button>
    <button class="pbtn" data-act="mini-toggle" aria-label="${app.playing ? 'Pausar' : 'Continuar'} narração">
      ${app.playing ? ic('pause','sm') : ic('play','sm')}
    </button>
  </div>`;
}

function toastHTML(){
  const err = app.toastKind === 'err';
  return `<div class="toast${app.sheet ? ' top' : ''}${err ? ' err' : ''}" role="${err ? 'alert' : 'status'}"><div class="u">${ic(err ? 'alert' : 'check','sm')}<span>${app.toast}</span></div></div>`;
}

let toastTimer = null;
function toast(msg, kind){
  app.toast = msg;
  app.toastKind = kind || 'ok';
  const screen = document.getElementById('screen');
  let t = document.querySelector('.toast');
  if (!t && screen){
    const wrap = document.createElement('div');
    wrap.innerHTML = toastHTML();
    t = wrap.firstElementChild;
    screen.appendChild(t);
  }
  if (t){
    const err = app.toastKind === 'err';
    t.classList.toggle('top', !!app.sheet);
    t.classList.toggle('err', err);
    t.setAttribute('role', err ? 'alert' : 'status');
    const span = t.querySelector('.u span');
    if (span) span.textContent = msg;
    const icon = t.querySelector('.u .ic');
    if (icon) icon.outerHTML = ic(err ? 'alert' : 'check','sm');
  }
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => {
    app.toast = null;
    const el = document.querySelector('.toast');
    if (el) el.remove();
  }, 2800);
}

/* ============================================================
   Telas — início (três variantes)
   ============================================================ */
function homeA(){
  const b = bookById('gsv');
  const novas = app.recs.filter(r => r.state === 'new').length;
  return `<div class="pad">
    <h1 class="h1">Boa noite</h1>
    <p class="lead">Você parou no capítulo 3 de <em>Grande Sertão: Veredas</em>.</p>

    <article class="hero">
      <div style="display:flex;gap:14px;align-items:flex-start">
        ${cover(b,'md')}
        <div style="flex:1;min-width:0">
          <p class="row-title" style="font-family:var(--serif);font-size:1.06em">${b.title}</p>
          <p class="row-sub">${b.author} · ${fmtTime(b.point.sec)} de ${fmtTime(b.point.total)}</p>
          <div class="progress" style="margin-top:12px"><i style="width:${pct(b)}%"></i></div>
          <p class="tiny muted" style="margin:6px 0 0">Ponto de leitura salvo</p>
        </div>
      </div>
      <div class="btn-row" style="margin-top:14px">
        <button class="btn primary" data-act="go" data-screen="leitor">Continuar ouvindo</button>
        <button class="btn" data-act="go" data-screen="livro" data-id="gsv">Ver livro</button>
      </div>
    </article>

    <h2 class="h2">Suas bibliotecas</h2>
    <div class="shelf">
      ${libraries.slice(0,3).map(l => `<button class="card" data-act="go" data-screen="acervo">
        <span class="n">${l.n}</span><span class="t">${l.name}</span></button>`).join('')}
    </div>

    <h2 class="h2">Para você</h2>
    ${app.net
      ? `<button class="row" data-act="go" data-screen="descobrir">
          <span class="row-main"><span class="row-title">${novas} sugestões esperando</span>
          <span class="row-sub">3 próximas do seu gosto, 2 para ampliar</span></span>
          <span class="row-end">${ic('right','sm')}</span>
        </button>`
      : `<div class="note warn">${ic('wifi','sm')}<div><strong>Sem internet</strong>
          Suas listas continuam aqui. Pedir novas sugestões precisa de conexão.</div></div>`}

    <h2 class="h2">Começar algo</h2>
    <button class="row" data-act="go" data-screen="cadastro">
      <span class="row-main"><span class="row-title">Cadastrar um livro</span>
      <span class="row-sub">Com ou sem arquivo</span></span>
      <span class="row-end">${ic('plus','sm')}</span>
    </button>
    <button class="row" data-act="go" data-screen="escolher">
      <span class="row-main"><span class="row-title">O que ler agora</span>
      <span class="row-sub">Escolher entre o que já está no acervo</span></span>
      <span class="row-end">${ic('right','sm')}</span>
    </button>
  </div>`;
}

function homeB(){
  const b = bookById('gsv');
  const semNota = books.filter(x => nota(x.rating).n === null).length;
  return `<div class="pad">
    <h1 class="h1">Sua mesa</h1>
    <p class="lead">Um livro aberto e quatro coisas por fazer.</p>

    <article class="hero">
      <div style="display:flex;gap:16px">
        ${cover(b,'lg')}
        <div style="flex:1;min-width:0">
          <p class="row-title" style="font-family:var(--serif);font-size:1.1em">${b.title}</p>
          <p class="row-sub">${b.author}</p>
          <p class="small" style="font-family:var(--serif);font-style:italic;color:var(--muted);margin:12px 0 0;line-height:1.45">
            “O sertão é do tamanho do mundo.”</p>
          <p class="tiny muted" style="margin:10px 0 0">${b.point.chapter} · ${fmtTime(b.point.sec)} de ${fmtTime(b.point.total)}</p>
        </div>
      </div>
      <button class="btn primary wide" style="margin-top:16px" data-act="go" data-screen="leitor">Continuar ouvindo</button>
    </article>

    <h2 class="h2">O que fazer agora</h2>
    <div class="card" style="padding:4px 16px">
      <button class="row" data-act="go" data-screen="cadastro">
        <span class="row-end">${ic('plus','sm')}</span>
        <span class="row-main"><span class="row-title">Cadastrar livro</span>
        <span class="row-sub">2 livros no acervo ainda sem arquivo</span></span>
      </button>
      <button class="row" data-act="go" data-screen="bibliotecas">
        <span class="row-end">${ic('shelf','sm')}</span>
        <span class="row-main"><span class="row-title">Organizar bibliotecas</span>
        <span class="row-sub">${libraries.length} bibliotecas · ${libraries.reduce((a,l)=>a+l.n,0)} livros guardados</span></span>
      </button>
      <button class="row" data-act="go" data-screen="acervo">
        <span class="row-end">${ic('clock','sm')}</span>
        <span class="row-main"><span class="row-title">Avaliar um livro</span>
        <span class="row-sub">${semNota} sem nota geral</span></span>
      </button>
      <button class="row" data-act="go" data-screen="descobrir">
        <span class="row-end">${ic('compass','sm')}</span>
        <span class="row-main"><span class="row-title">Pedir uma recomendação</span>
        <span class="row-sub">${app.recs.filter(r=>r.state==='new').length} sugestões na lista atual</span></span>
      </button>
    </div>

    <h2 class="h2">Recentes</h2>
    ${books.slice(1,4).map(bookRow).join('')}
  </div>`;
}

function homeC(){
  const filtro = current().filter || 'lendo';
  const list = filtro === 'todos' ? books : books.filter(x => x.status === filtro);
  return `<div class="pad" style="padding-top:10px">
    <h1 class="h1">Estante</h1>
    <p class="lead">${books.length} livros · ${libraries.length} bibliotecas</p>
    <div class="chiprow">
      ${[['lendo','Lendo'],['quero ler','Quero ler'],['concluido','Concluído'],['todos','Todos']].map(([k,l]) =>
        `<button class="chip" data-act="filtro" data-id="${k}" aria-pressed="${filtro===k}">${l}</button>`).join('')}
      <button class="chip" data-act="go" data-screen="bibliotecas">Bibliotecas</button>
    </div>
    ${list.length ? list.map(bookRow).join('') : `<p class="muted small">Nada neste filtro.</p>`}
    <button class="btn wide" style="margin-top:20px" data-act="go" data-screen="cadastro">${ic('plus','sm')} Cadastrar livro</button>
  </div>`;
}

function bookRow(b){
  const n = nota(b.rating);
  return `<button class="row" data-act="go" data-screen="livro" data-id="${b.id}">
    ${cover(b,'sm')}
    <span class="row-main">
      <span class="row-title">${b.title}</span>
      <span class="row-sub">${b.author}</span>
      <span class="row-sub" style="margin-top:5px">
        <span class="tag" style="margin-right:6px">${STATUS[b.status]}</span>${n.n === null ? 'sem avaliação' : n.txt}
      </span>
    </span>
    <span class="row-end">${ic('right','sm')}</span>
  </button>`;
}

/* ============================================================
   Acervo, bibliotecas, livro
   ============================================================ */
function acervo(cur){
  const filtro = cur.filter || 'todos';
  const list = filtro === 'todos' ? books : books.filter(b => b.status === filtro);
  const semArquivo = books.filter(b => !b.file).length;
  return `<div class="pad">
    <h1 class="h1">Acervo</h1>
    <p class="lead">${books.length} livros · ${semArquivo} sem arquivo de leitura</p>
    <div class="chiprow">
      ${[['todos','Todos'],['lendo','Lendo'],['quero ler','Quero ler'],['concluido','Concluído'],['pausado','Pausado']].map(([k,l]) =>
        `<button class="chip" data-act="filtro-acervo" data-id="${k}" aria-pressed="${filtro===k}">${l}</button>`).join('')}
    </div>
    ${list.map(bookRow).join('')}
    <button class="btn wide" style="margin-top:22px" data-act="go" data-screen="cadastro">${ic('plus','sm')} Cadastrar livro</button>
  </div>`;
}

function bibliotecas(){
  return `<div class="pad">
    <h1 class="h1">Bibliotecas</h1>
    <p class="lead">Coleções temáticas. O livro fica no acervo mesmo fora delas.</p>
    ${libraries.map(l => `<button class="row" data-act="toast" data-msg="Abrindo ${l.name}">
      <span class="row-end">${ic('folder','sm')}</span>
      <span class="row-main"><span class="row-title">${l.name}</span>
      <span class="row-sub">${l.n} ${l.n === 1 ? 'livro' : 'livros'}</span></span>
      <span class="row-end">${ic('right','sm')}</span>
    </button>`).join('')}
    <button class="btn wide" style="margin-top:20px" data-act="sheet" data-kind="nova-biblioteca">${ic('plus','sm')} Nova biblioteca</button>
    <p class="tiny muted" style="margin-top:16px">Excluir uma biblioteca não exclui os livros nem as avaliações.</p>
  </div>`;
}

function livro(cur){
  const b = bookById(cur.id);
  const n = nota(b.rating);
  const p = b.point;
  return `<div class="pad">
    <div style="display:flex;gap:16px;margin:10px 0 20px">
      ${cover(b,'lg')}
      <div style="flex:1;min-width:0">
        <h1 class="h1" style="font-size:1.3em;margin:0 0 6px">${b.title}</h1>
        <p class="meta">${b.author} · ${b.year}</p>
        <div style="margin-top:12px;display:flex;gap:8px;flex-wrap:wrap">
          <button class="chip" data-act="sheet" data-kind="estado" data-id="${b.id}">${STATUS[b.status]} ${ic('sliders','sm')}</button>
        </div>
      </div>
    </div>

    <div class="nota">
      <b>${n.n === null ? '—' : n.n.toLocaleString('pt-BR',{minimumFractionDigits:1,maximumFractionDigits:1})}</b>
      <span>${n.n === null ? 'sem avaliação' : `${n.count}/4 critérios preenchidos`}</span>
    </div>
    <div class="btn-row" style="margin-top:10px">
      <button class="btn" data-act="go" data-screen="avaliar" data-id="${b.id}">${n.n === null ? 'Avaliar' : 'Revisar avaliação'}</button>
      ${b.file
        ? `<button class="btn primary" data-act="go" data-screen="leitor">${b.status === 'lendo' ? 'Continuar ouvindo' : 'Ouvir'}</button>`
        : `<button class="btn primary" data-act="sheet" data-kind="arquivo" data-id="${b.id}">Adicionar arquivo</button>`}
    </div>

    <h2 class="h2">Onde você parou</h2>
    ${p ? `<div class="card" style="padding:14px 16px">
      <p class="row-title" style="font-size:.92em">${p.chapter}</p>
      <p class="row-sub">${fmtTime(p.sec)} de ${fmtTime(p.total)} · ponto salvo neste arquivo</p>
      <div class="progress" style="margin-top:10px"><i style="width:${pct(b)}%"></i></div>
    </div>` : `<p class="small muted">Sem ponto de leitura. Abrir o arquivo não inicia uma leitura sozinho.</p>`}

    <h2 class="h2">Bibliotecas</h2>
    <div style="display:flex;gap:8px;flex-wrap:wrap">
      ${b.libs.length ? b.libs.map(l => `<span class="chip plain">${l}</span>`).join('') : '<span class="small muted">Em nenhuma biblioteca</span>'}
      <button class="chip" data-act="sheet" data-kind="bibliotecas" data-id="${b.id}">Organizar</button>
    </div>

    <h2 class="h2">Arquivo</h2>
    ${b.file ? `<div class="card" style="padding:12px 16px;display:flex;gap:12px;align-items:center">
        ${ic('book','sm')}
        <div style="flex:1"><p class="row-title" style="font-size:.9em">${b.file.kind.toUpperCase()} · ${b.file.size}</p>
        <p class="row-sub">Cópia guardada pelo aplicativo</p></div>
        <button class="btn sm" data-act="toast" data-msg="Arquivo preservado ao sair da biblioteca">Manter</button>
      </div>`
      : `<div class="note">${ic('book','sm')}<div><strong>Sem arquivo</strong>
          O cadastro, a avaliação e o histórico valem sem arquivo. Adicione um EPUB ou PDF para ouvir.</div></div>`}

    <h2 class="h2">Histórico de leituras</h2>
    ${b.history.length ? b.history.map(h => `<p class="small" style="margin:0 0 8px;color:var(--muted)">${h.when}${h.note ? ' · ' + h.note : ''}</p>`).join('')
      : '<p class="small muted">Nenhuma leitura registrada.</p>'}
    <button class="btn ghost" style="padding:0;margin-top:8px" data-act="toast" data-msg="Registro de leitura feito fora do app">Registrar leitura fora do app</button>
  </div>`;
}
