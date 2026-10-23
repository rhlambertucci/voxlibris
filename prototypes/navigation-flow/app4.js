
/* ============================================================
   Folhas (sheets)
   ============================================================ */
function sheetHTML(){
  const s = app.sheet;
  return `<div class="scrim" data-act="fechar-sheet"></div>
    <div class="sheet" role="dialog" aria-modal="true" aria-labelledby="sheet-title">
      <div class="grab"></div>${sheetBody(s)}
    </div>`;
}

function sheetBody(s){
  if (s.kind === 'arquivo'){
    return `<h3 id="sheet-title">Escolher arquivo</h3>
      <p class="sub">Do armazenamento do aparelho. O aplicativo guarda uma cópia própria; apagar o original depois não remove a cópia.</p>
      <button class="row" data-act="pick-file" data-id="epub" data-kind="${s.id || 'draft'}">
        <span class="row-end">${ic('book','sm')}</span>
        <span class="row-main"><span class="row-title">torto-arado.epub</span>
        <span class="row-sub">EPUB · 1,8 MB</span></span>
      </button>
      <button class="row" data-act="pick-file" data-id="pdf" data-kind="${s.id || 'draft'}">
        <span class="row-end">${ic('book','sm')}</span>
        <span class="row-main"><span class="row-title">digitalizado.pdf</span>
        <span class="row-sub">PDF · 6,1 MB</span></span>
      </button>
      <button class="btn wide" style="margin-top:14px" data-act="fechar-sheet">Cancelar</button>`;
  }

  if (s.kind === 'rec-libs'){
    const r = app.recs.find(x => x.id === s.id);
    const libs = s.libs || [];
    return `<h3 id="sheet-title">Quero ler</h3>
      <p class="sub">${r.title} entra no acervo como “quero ler”. Bibliotecas são opcionais.</p>
      <div style="display:flex;gap:8px;flex-wrap:wrap;margin-bottom:18px">
        ${libraries.map(l => `<button class="chip" data-act="rec-lib" data-id="${l.name}" aria-pressed="${libs.includes(l.name)}">${l.name}</button>`).join('')}
      </div>
      <button class="btn primary wide" data-act="rec-confirmar" data-id="${r.id}">Guardar no acervo</button>
      <button class="btn wide" style="margin-top:8px" data-act="fechar-sheet">Cancelar</button>`;
  }

  if (s.kind === 'bibliotecas'){
    const b = bookById(s.id);
    return `<h3 id="sheet-title">Bibliotecas</h3>
      <p class="sub">Um livro pode estar em várias. A avaliação é uma só.</p>
      ${libraries.map(l => `<button class="row" data-act="toggle-lib" data-id="${l.name}" data-book="${b.id}" aria-pressed="${b.libs.includes(l.name)}">
        <span class="row-main"><span class="row-title" style="font-weight:500">${l.name}</span></span>
        <span class="row-end">${b.libs.includes(l.name) ? ic('check','sm') : ''}</span>
      </button>`).join('')}
      <button class="btn primary wide" style="margin-top:14px" data-act="fechar-sheet">Pronto</button>`;
  }

  if (s.kind === 'estado'){
    const b = bookById(s.id);
    return `<h3 id="sheet-title">Estado de leitura</h3>
      <p class="sub">Independente das bibliotecas. Abrir o arquivo não muda o estado sozinho.</p>
      ${Object.entries(STATUS).map(([k,l]) => `<button class="row" data-act="set-estado" data-id="${k}" data-book="${b.id}" aria-pressed="${b.status === k}">
        <span class="row-main"><span class="row-title" style="font-weight:500">${l}</span></span>
        <span class="row-end">${b.status === k ? ic('check','sm') : ''}</span>
      </button>`).join('')}`;
  }

  if (s.kind === 'rec-mais'){
    const r = app.recs.find(x => x.id === s.id);
    return `<h3 id="sheet-title">${r.title}</h3>
      <p class="sub">Estas escolhas não mudam suas avaliações.</p>
      <button class="row" data-act="rec-bloquear" data-id="${r.id}">
        <span class="row-main"><span class="row-title">Não recomendar esta obra</span>
        <span class="row-sub">Sai das próximas listas até você desfazer</span></span>
      </button>
      <button class="row" data-act="toast" data-msg="Sugestão marcada como já lida">
        <span class="row-main"><span class="row-title">Já li este livro</span>
        <span class="row-sub">Cadastra no acervo como concluído</span></span>
      </button>
      <button class="btn wide" style="margin-top:14px" data-act="fechar-sheet">Fechar</button>`;
  }

  if (s.kind === 'nova-biblioteca'){
    return `<h3 id="sheet-title">Nova biblioteca</h3>
      <p class="sub">Uma coleção temática. O livro continua no acervo mesmo fora dela.</p>
      <label class="label" for="lib-nome">Nome</label>
      <input class="field" id="lib-nome" placeholder="Ex.: Para o carro">
      <button class="btn primary wide" style="margin-top:14px" data-act="criar-biblioteca">Criar biblioteca</button>
      <button class="btn wide" style="margin-top:8px" data-act="fechar-sheet">Cancelar</button>`;
  }

  if (s.kind === 'drawer'){
    return `<h3 id="sheet-title">Navegação</h3>
      <p class="sub">Variante B: um hub, sem abas fixas.</p>
      ${[['home','Estante','shelf'],['descobrir','Descobrir','compass'],['perfil','Perfil','user'],
         ['bibliotecas','Bibliotecas','folder'],['ajustes','Ajustes','sliders']].map(([k,l,i]) =>
        `<button class="row" data-act="tab" data-tab="${k}">
          <span class="row-end">${ic(i,'sm')}</span>
          <span class="row-main"><span class="row-title" style="font-weight:500">${l}</span></span>
        </button>`).join('')}
      <button class="btn wide" style="margin-top:14px" data-act="fechar-sheet">Fechar</button>`;
  }
  return '';
}

function openSheet(kind, data = {}){
  app.sheetOpener = sigOf(document.activeElement);
  app.sheet = { kind, ...data };
  app.toast = null;
  render({ keepFocus:true });
  const field = document.querySelector('.sheet input:not([type="radio"]):not([type="checkbox"]), .sheet textarea');
  if (field){ field.focus({ preventScroll:true }); return; }
  const h = document.getElementById('sheet-title');
  if (h){ h.tabIndex = -1; h.focus({ preventScroll:true }); }
}

function closeSheet(silent){
  const opener = app.sheetOpener;
  app.sheet = null; app.sheetOpener = null;
  if (!silent){
    render({ keepFocus:true });
    if (opener){
      const el = document.querySelector(opener);
      if (el) el.focus({ preventScroll:true });
    }
  }
}

/* ============================================================
   Reprodução
   ============================================================ */
function togglePlay(){
  const b = bookById(app.now);
  if (app.voiceName === 'Alex' && !app.voice){
    toast('Baixe a voz Alex para ouvir.', 'err');
    return;
  }
  if (app.playing){
    app.playing = false;
    render({ keepFocus:true });
    return;
  }
  app.playing = true;
  app.failAt = null;
  render({ keepFocus:true });
  startTick();
  if (app.failNext){
    app.failNext = false;
    setTimeout(() => {
      app.playing = false;
      app.failAt = b.point.sec;
      render({ keepFocus:true });
    }, 1500);
  }
}

function startTick(){
  if (app.tick) return;
  app.tick = setInterval(() => {
    if (!app.playing){ clearInterval(app.tick); app.tick = null; return; }
    const b = bookById(app.now);
    if (!b.point) return;
    b.point.sec = Math.min(b.point.total, b.point.sec + 1);
    const t = document.getElementById('ptime');
    if (t) t.textContent = fmtTime(b.point.sec);
    const bar = document.querySelector('#content .progress > i');
    if (bar) bar.style.width = pct(b) + '%';
    const ps = document.querySelector('.playbar .ps');
    if (ps) ps.textContent = b.point.chapter + ' · ' + fmtTime(b.point.sec);
    const pr = document.getElementById('ponto');
    if (pr && document.activeElement !== pr){
      pr.value = b.point.sec;
      pr.setAttribute('aria-valuetext', `${fmtTime(b.point.sec)} de ${fmtTime(b.point.total)}`);
    }
  }, 1000);
}

function updateNota(){
  const b = bookById(current().id || 'gsv');
  const n = nota(b.rating);
  const big = document.querySelector('#nota-live b');
  const sub = document.getElementById('nota-sub');
  if (big) big.textContent = n.n === null ? '—' : n.n.toLocaleString('pt-BR',{minimumFractionDigits:1,maximumFractionDigits:1});
  if (sub) sub.textContent = n.n === null ? 'sem avaliação' : `${n.count}/4 critérios preenchidos`;
}

/* ============================================================
   Eventos
   ============================================================ */
document.addEventListener('click', e => {
  const el = e.target.closest('[data-act]');
  if (!el) return;
  const act = el.dataset.act;

  switch (act){
    case 'variant-prev': cycleVariant(-1); return;
    case 'variant-next': cycleVariant(1); return;

    case 'roteiro': roteiro(el.dataset.step); return;
    case 'toggle-net': app.net = !app.net; render({ keepFocus:true }); return;
    case 'toggle-voz': app.voice = !app.voice; render({ keepFocus:true }); return;
    case 'toggle-pdf': app.pdfScan = !app.pdfScan; render({ keepFocus:true }); return;
    case 'toggle-falha': app.failNext = !app.failNext; render({ keepFocus:true }); return;
    case 'tema': setTheme(el.dataset.v); return;
    case 'escala': setScale(el.dataset.v); return;
    case 'movimento': setMotion(el.dataset.v); return;
    case 'copiar': copiar(); return;
    case 'reiniciar': location.href = location.pathname + '?variant=' + app.variant; return;
    case 'painel': togglePainel(); return;

    case 'back': back(); return;
    case 'tab':
      if (app.sheet) closeSheet(true);
      root(el.dataset.tab);
      return;
    case 'go':
      if (app.sheet) closeSheet(true);
      go(el.dataset.screen, el.dataset.id ? { id:el.dataset.id } : {});
      return;
    case 'drawer': openSheet('drawer'); return;
    case 'sheet': openSheet(el.dataset.kind, { id:el.dataset.id }); return;
    case 'fechar-sheet': closeSheet(); return;
    case 'toast': toast(el.dataset.msg || 'Feito'); return;

    case 'filtro':
    case 'filtro-acervo':
      current().filter = el.dataset.id;
      render({ keepFocus:true });
      return;

    case 'buscar': {
      const q = (document.getElementById('q')?.value || '').trim().toLowerCase();
      app.draft.q = document.getElementById('q')?.value || '';
      app.draft.results = RESULTS.filter(r => !q || r.title.toLowerCase().includes(q) || r.author.toLowerCase().includes(q));
      if (!app.draft.results.length) app.draft.results = RESULTS;
      render({ keepFocus:true });
      return;
    }
    case 'manual':
      app.draft = { ...app.draft, step:2, title:'', author:'', year:'', dupWarning:false };
      render({ scroll:false, focus:true });
      return;
    case 'usar-resultado': {
      const r = RESULTS[Number(el.dataset.idx)];
      app.draft = { ...app.draft, step:2, title:r.title, author:r.author, year:String(r.year), dupWarning:!!r.dup };
      render({ scroll:false, focus:true });
      return;
    }
    case 'sem-arquivo':
      app.draft.file = null; app.draft.error = null;
      render({ keepFocus:true });
      return;
    case 'pick-file': {
      const kind = el.dataset.id;
      const target = el.dataset.kind;
      if (kind === 'pdf' && app.pdfScan){
        app.draft.error = 'incompativel';
        app.draft.file = null;
      } else {
        const file = { kind, size: kind === 'pdf' ? '6,1 MB' : '1,8 MB' };
        if (target === 'draft'){ app.draft.file = file; app.draft.error = null; }
        else {
          const b = bookById(target);
          if (b) b.file = file;
        }
      }
      closeSheet(true);
      render({ keepFocus:true });
      return;
    }
    case 'cadastro-passo3':
      if (!(app.draft.title || '').trim()){ toast('Informe ao menos o título.', 'err'); const f = document.getElementById('f-title'); if (f) f.focus(); return; }
      app.draft.step = 3;
      render({ scroll:false, focus:true });
      return;
    case 'draft-lib': {
      const name = el.dataset.id;
      const libs = app.draft.libs || [];
      app.draft.libs = libs.includes(name) ? libs.filter(x => x !== name) : [...libs, name];
      render({ keepFocus:true });
      return;
    }
    case 'draft-status':
      app.draft.status = el.dataset.id;
      render({ keepFocus:true });
      return;
    case 'salvar-livro': salvarLivro(); return;

    case 'limpar-criterio': {
      const b = bookById(current().id);
      delete b.rating[el.dataset.id];
      render({ keepFocus:true });
      return;
    }
    case 'salvar-avaliacao': {
      const b = bookById(el.dataset.id);
      const ta = document.getElementById('comentario');
      if (ta) b.comment = ta.value;
      back();
      toast('Avaliação salva. Nota geral recalculada.');
      return;
    }

    case 'ctx': {
      const ctx = app.draft.ctx || [];
      const t = el.dataset.id;
      app.draft.ctx = ctx.includes(t) ? ctx.filter(x => x !== t) : [...ctx, t];
      render({ keepFocus:true });
      return;
    }
    case 'pedir':
      if (!app.net){ toast('Sem internet para gerar a lista.', 'err'); return; }
      app.recsMade = true;
      render({ scroll:false, focus:true });
      return;
    case 'nova-lista':
      app.recs.forEach(r => { if (r.state !== 'saved') r.state = 'new'; });
      toast('Nova lista gerada com o mesmo perfil.');
      render({ keepFocus:true });
      return;
    case 'rec-agora-nao': {
      const r = app.recs.find(x => x.id === el.dataset.id);
      r.state = 'later';
      render({ keepFocus:true });
      toast('Adiada. Fica em “Agora não” para reconsiderar.');
      return;
    }
    case 'rec-voltar': {
      const r = app.recs.find(x => x.id === el.dataset.id);
      r.state = 'new';
      render({ keepFocus:true });
      return;
    }
    case 'rec-lib': {
      const libs = app.sheet.libs || [];
      app.sheet.libs = libs.includes(el.dataset.id) ? libs.filter(x => x !== el.dataset.id) : [...libs, el.dataset.id];
      render({ keepFocus:true });
      return;
    }
    case 'rec-confirmar': {
      const r = app.recs.find(x => x.id === el.dataset.id);
      r.state = 'saved';
      const id = 'rec-' + r.id;
      if (!bookById(id)){
        books.unshift({ id, title:r.title, author:r.author, year:r.year, status:'quero ler',
          libs:(app.sheet.libs || []).slice(), file:null, rating:{}, comment:'', point:null, history:[] });
        COVER[id] = r.cover;
      }
      closeSheet(true);
      render({ keepFocus:true });
      toast('Guardado no acervo como “quero ler”.');
      return;
    }
    case 'rec-bloquear': {
      const r = app.recs.find(x => x.id === el.dataset.id);
      r.state = 'blocked';
      closeSheet(true);
      render({ keepFocus:true });
      toast('Obra bloqueada para novas sugestões.');
      return;
    }

    case 'play': togglePlay(); return;
    case 'mini-toggle': togglePlay(); return;
    case 'pular': {
      const b = bookById(app.now);
      b.point.sec = Math.max(0, Math.min(b.point.total, b.point.sec + Number(el.dataset.id)));
      render({ keepFocus:true });
      return;
    }
    case 'voz':
      app.voiceName = el.dataset.id;
      if (app.voiceName === 'Alex' && !app.voice) toast('Alex ainda não está instalado.', 'err');
      render({ keepFocus:true });
      return;
    case 'baixar-voz':
      if (!app.net){ toast('Sem internet para baixar a voz.', 'err'); return; }
      app.voice = true;
      render({ keepFocus:true });
      toast('Alex baixado. A narração funciona offline.');
      return;
    case 'usar-santa':
      app.voiceName = 'Santa';
      render({ keepFocus:true });
      return;
    case 'retomar':
      app.failAt = null;
      app.playing = true;
      render({ keepFocus:true });
      startTick();
      return;

    case 'onb-next': {
      const g = document.getElementById('gosto');
      const ev = document.getElementById('evita');
      if (g) app.draft.gosto = g.value;
      if (ev) app.draft.evita = ev.value;
      current().step = Math.min(3, (current().step || 1) + 1);
      render({ scroll:false, focus:true });
      return;
    }
    case 'onb-pular': {
      const g = document.getElementById('gosto');
      if (g) app.draft.gosto = g.value;
      current().step = 3;
      render({ scroll:false, focus:true });
      return;
    }
    case 'onb-conversar': go('conversa'); return;
    case 'onb-fim':
      root('home');
      toast('Perfil criado. Cadastre seu primeiro livro.');
      return;
    case 'gosto-chip': {
      const g = document.getElementById('gosto');
      if (g) g.value = (g.value ? g.value + ', ' : '') + el.dataset.id;
      app.draft.gosto = g ? g.value : app.draft.gosto;
      return;
    }

    case 'toggle-lib': {
      const b = bookById(el.dataset.book);
      const name = el.dataset.id;
      b.libs = b.libs.includes(name) ? b.libs.filter(x => x !== name) : [...b.libs, name];
      render({ keepFocus:true });
      return;
    }
    case 'set-estado': {
      const b = bookById(el.dataset.book);
      b.status = el.dataset.id;
      closeSheet(true);
      render({ keepFocus:true });
      toast('Estado alterado para ' + STATUS[b.status] + '.');
      return;
    }
    case 'criar-biblioteca': {
      const name = (document.getElementById('lib-nome')?.value || '').trim();
      const field = document.getElementById('lib-nome');
      if (!name){
        toast('Dê um nome à biblioteca.', 'err');
        if (field) field.focus();
        return;
      }
      if (libraries.some(l => l.name.toLocaleLowerCase('pt-BR') === name.toLocaleLowerCase('pt-BR'))){
        toast('Já existe uma biblioteca com esse nome.', 'err');
        if (field) field.focus();
        return;
      }
      libraries.push({ name, n:0 });
      closeSheet(true);
      render({ keepFocus:true });
      toast('Biblioteca “' + name + '” criada.');
      return;
    }
  }
});

document.addEventListener('input', e => {
  const el = e.target;

  if (el.id === 'q'){ app.draft.q = el.value; return; }
  if (el.id === 'f-title'){ app.draft.title = el.value; return; }
  if (el.id === 'f-author'){ app.draft.author = el.value; return; }
  if (el.id === 'f-year'){ app.draft.year = el.value; return; }
  if (el.id === 'comentario'){
    const b = bookById(current().id);
    if (b) b.comment = el.value;
    return;
  }
  if (el.id === 'speed'){
    app.speed = Number(el.value);
    const out = document.getElementById('speed-out');
    if (out) out.textContent = app.speed.toLocaleString('pt-BR',{minimumFractionDigits:2}) + '×';
    el.setAttribute('aria-valuetext', app.speed.toLocaleString('pt-BR') + ' vezes');
    return;
  }
  if (el.id === 'ponto'){
    const b = bookById(app.now);
    b.point.sec = Number(el.value);
    const t = document.getElementById('ptime');
    if (t) t.textContent = fmtTime(b.point.sec);
    const bar = document.querySelector('#content .progress > i');
    if (bar) bar.style.width = pct(b) + '%';
    el.setAttribute('aria-valuetext', `${fmtTime(b.point.sec)} de ${fmtTime(b.point.total)}`);
    return;
  }
  if (el.dataset.crit){
    const b = bookById(current().id);
    const v = Number(el.value);
    b.rating[el.dataset.crit] = v;
    const out = document.querySelector(`[data-out="${el.dataset.crit}"]`);
    if (out) out.textContent = v.toLocaleString('pt-BR');
    el.setAttribute('aria-valuetext', v.toLocaleString('pt-BR'));
    const clear = document.querySelector(`[data-act="limpar-criterio"][data-id="${el.dataset.crit}"]`);
    if (clear) clear.disabled = false;
    updateNota();
    return;
  }
  if (el.id === 'notes'){
    try { localStorage.setItem('vox-notes', el.value); } catch (_) {}
  }
});

document.addEventListener('keydown', e => {
  if (e.key === 'Escape' && app.sheet){ closeSheet(); return; }
  const tag = (document.activeElement?.tagName || '').toLowerCase();
  if (['input','textarea','select'].includes(tag) || document.activeElement?.isContentEditable) return;
  if (e.key === 'ArrowRight'){ e.preventDefault(); cycleVariant(1); }
  if (e.key === 'ArrowLeft'){ e.preventDefault(); cycleVariant(-1); }
});

/* ============================================================
   Fluxos do laboratório
   ============================================================ */
function salvarLivro(){
  const d = app.draft;
  const id = 'novo-' + (books.length + 1);
  books.unshift({
    id,
    title: (d.title || '').trim() || 'Sem título',
    author: (d.author || '').trim() || 'Autor desconhecido',
    year: d.year || '',
    status: d.status || 'quero ler',
    libs: (d.libs || []).slice(),
    file: d.file || null,
    rating: {}, comment: '', point: null, history: []
  });
  (d.libs || []).forEach(name => {
    const l = libraries.find(x => x.name === name);
    if (l) l.n += 1;
  });
  app.stack = [{ screen:'home' }];
  go('livro', { id });
  toast('Livro salvo no acervo.');
}

function roteiro(n){
  app.done.add(String(n));
  app.playing = false;
  app.failAt = null;
  if (n === '1'){
    app.stack = [{ screen:'onboarding', step:1 }];
    app.draft = {};
    render({ scroll:false, focus:true });
  } else if (n === '2'){
    app.stack = [{ screen:'home' }];
    go('cadastro');
    app.draft.q = 'Torto';
    render({ keepFocus:true });
  } else if (n === '3'){
    app.pdfScan = true;
    app.stack = [{ screen:'home' }];
    go('cadastro');
    app.draft.q = 'Torto';
    render({ keepFocus:true });
    toast('Simulador ligado: o PDF virá digitalizado.');
  } else if (n === '4'){
    app.stack = [{ screen:'home' }];
    go('livro', { id:'gsv' });
  } else if (n === '5'){
    app.recsMade = false;
    app.stack = [{ screen:'descobrir' }];
    render({ scroll:false, focus:true });
  } else if (n === '6'){
    app.stack = [{ screen:'home' }];
    go('leitor');
  }
  syncLab();
}

function cycleVariant(dir){
  const order = ['A','B','C'];
  const i = order.indexOf(app.variant);
  setVariant(order[(i + dir + order.length) % order.length]);
}

function setVariant(v){
  app.variant = v;
  const url = new URL(location.href);
  url.searchParams.set('variant', v);
  history.replaceState(null, '', url);
  render({ scroll:false, focus:true });
}

function setTheme(v){
  app.theme = v;
  document.documentElement.dataset.theme = v;
  syncLab();
}

function setScale(v){
  app.scale = v;
  document.documentElement.dataset.scale = v;
  syncLab();
}

function setMotion(v){
  app.reduce = v === '1';
  document.documentElement.dataset.reduce = app.reduce ? '1' : '0';
  syncLab();
}

function togglePainel(){
  const p = document.getElementById('panel');
  const open = p.dataset.open === '1';
  p.dataset.open = open ? '0' : '1';
  document.querySelector('.panel-toggle').setAttribute('aria-expanded', String(!open));
}

function copiar(){
  const txt = `Protótipo #11 — variante ${app.variant}, tema ${app.theme}, texto ${Math.round(Number(app.scale)*100)}%\n`
    + `Tarefas visitadas: ${[...app.done].sort().join(', ') || 'nenhuma'}\n\n`
    + (document.getElementById('notes')?.value || '(sem anotações)');
  const done = () => {
    const b = document.querySelector('[data-act="copiar"]');
    if (b){ const t = b.textContent; b.textContent = 'Copiado'; setTimeout(() => b.textContent = t, 1600); }
  };
  if (navigator.clipboard?.writeText){
    navigator.clipboard.writeText(txt).then(done).catch(() => fallbackCopy(txt, done));
  } else fallbackCopy(txt, done);
}

function fallbackCopy(txt, done){
  const ta = document.createElement('textarea');
  ta.value = txt;
  ta.style.position = 'fixed'; ta.style.opacity = '0';
  document.body.appendChild(ta);
  ta.select();
  try { document.execCommand('copy'); done(); } catch (_) {}
  ta.remove();
}

function syncLab(){
  const label = { A:'Abas', B:'Mesa', C:'Estante' }[app.variant];
  document.getElementById('vlabel').innerHTML = `<b>${app.variant}</b> · ${label}`;

  const setT = (act, on) => {
    const el = document.querySelector(`[data-act="${act}"]`);
    if (el) el.setAttribute('aria-pressed', String(on));
  };
  setT('toggle-net', app.net);
  setT('toggle-voz', app.voice);
  setT('toggle-pdf', app.pdfScan);
  setT('toggle-falha', app.failNext);

  const netHint = document.getElementById('net-hint');
  if (netHint) netHint.textContent = app.net ? 'recomendações e busca disponíveis' : 'app funciona; IA e busca paradas';
  const vozHint = document.getElementById('voz-hint');
  if (vozHint) vozHint.textContent = app.voice ? 'modelo presente no aparelho' : 'precisa baixar uma vez';

  document.querySelectorAll('[data-act="tema"]').forEach(b => b.setAttribute('aria-pressed', String(b.dataset.v === app.theme)));
  document.querySelectorAll('[data-act="escala"]').forEach(b => b.setAttribute('aria-pressed', String(b.dataset.v === app.scale)));
  document.querySelectorAll('[data-act="movimento"]').forEach(b => b.setAttribute('aria-pressed', String((b.dataset.v === '1') === app.reduce)));

  document.querySelectorAll('[data-act="roteiro"]').forEach(b => {
    if (app.done.has(b.dataset.step)) b.dataset.done = '1';
  });
}

/* ============================================================
   Início
   ============================================================ */
(function init(){
  const params = new URLSearchParams(location.search);
  const v = (params.get('variant') || 'A').toUpperCase();
  if (['A','B','C'].includes(v)) app.variant = v;
  if (params.get('theme') === 'noturno'){ app.theme = 'noturno'; document.documentElement.dataset.theme = 'noturno'; }
  try {
    const n = localStorage.getItem('vox-notes');
    if (n) document.getElementById('notes').value = n;
  } catch (_) {}
  render({ scroll:false });
})();
})();
