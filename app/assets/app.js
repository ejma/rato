'use strict';
const $ = s => document.querySelector(s), A = window.App;
const esc = s => String(s).replace(/[&<>"']/g, c => '&#' + c.charCodeAt(0) + ';');
const M = 60000;
let S = null, tab = 'hoy', range = 7, sel = null, stack = [], form = null, allApps = false;
const TICK = '<svg viewBox="0 0 16 16" aria-hidden="true"><path d="M2.5 8.5l3.5 3.5 7.5-8"/></svg>';
const CROSS = '<svg viewBox="0 0 16 16" aria-hidden="true"><path d="M3.5 3.5l9 9M12.5 3.5l-9 9"/></svg>';

/* ---- formato ---- */
const dur = ms => {
  const m = Math.floor(ms / M);
  if (m < 1) return ms > 0 ? '<1 min' : '0 min';
  return m < 60 ? m + ' min' : Math.floor(m / 60) + ' h' + (m % 60 ? ' ' + m % 60 + ' min' : '');
};
const big = ms => {
  const m = Math.floor(ms / M), h = Math.floor(m / 60);
  return (h ? h + '<i>h</i>' : '') + (m % 60) + '<i>min</i>';
};
const D = s => { const [y, m, d] = s.split('-').map(Number); return new Date(y, m - 1, d); };
const iso = d => d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0');
const back = (s, n) => { const d = D(s); d.setDate(d.getDate() - n); return iso(d); };
const wd = s => 'DLMXJVS'[D(s).getDay()];
const long = s => { const t = D(s).toLocaleDateString('es-ES', { weekday: 'long', day: 'numeric', month: 'long' }); return t[0].toUpperCase() + t.slice(1); };
const short = s => D(s).toLocaleDateString('es-ES', { day: 'numeric', month: 'short' });
const name = p => S.labels[p] || p;
const plural = (n, a, b) => n + ' ' + (n === 1 ? a : b);

/* ---- datos ---- */
const day = d => S.days[d];
const total = (d, apps) => {
  const x = day(d); if (!x) return 0;
  if (!apps || apps[0] === '*') return Object.values(x.a).reduce((s, v) => s + v[0], 0);
  return apps.reduce((s, p) => s + (x.a[p] ? x.a[p][0] : 0), 0);
};
const rank = d => { const x = day(d); return x ? Object.entries(x.a).map(([p, v]) => ({ p, ms: v[0], n: v[1] })).sort((a, b) => b.ms - a.ms) : []; };
// Media de los días terminados con datos entre hace "from" y hace "to" días
const avg = (from, to, apps) => mean(from, to, d => total(d, apps));
const avgUnl = (from, to) => mean(from, to, d => day(d).u || 0);
const mean = (from, to, val) => {
  let s = 0, n = 0;
  for (let i = from; i <= to; i++) { const d = back(S.today, i); if (day(d)) { s += val(d); n++; } }
  return n ? { ms: s / n, n } : null;
};

/* ---- iconos: se piden al sistema poco a poco ---- */
const icons = {};
const ic = p => `<img class="ic${icons[p] ? ' has' : ''}" alt="" data-p="${esc(p)}"${icons[p] ? ` src="${icons[p]}"` : ''}>`;
let iconT;
const loadIcons = () => {
  clearTimeout(iconT);
  const next = () => {
    const el = [...document.querySelectorAll('.ic:not(.has):not([data-x])')].find(e => { const r = e.getBoundingClientRect(); return r.height && r.bottom > -200 && r.top < innerHeight + 400; });
    if (!el) return;
    const p = el.dataset.p, src = icons[p] || (icons[p] = A.icon(p));
    if (src) { el.src = src; el.classList.add('has'); } else el.dataset.x = 1;
    iconT = setTimeout(next, 0);
  };
  iconT = setTimeout(next, 30);
};

/* ---- cinta del día: cada marca es un rato de uso real, a escala ---- */
const tape = (date, apps, h, col) => {
  const s = S.segs[date] || {}, W = 86400, end = date === S.today ? S.now / 1000 : W;
  let r = '';
  for (const p of apps || Object.keys(s)) {
    const a = s[p] || [];
    for (let i = 0; i < a.length; i += 2) r += `<rect x="${a[i]}" width="${Math.max(170, a[i + 1] - a[i])}" height="${h}"/>`;
  }
  return `<svg viewBox="0 0 ${W} ${h}" preserveAspectRatio="none" aria-hidden="true"><rect width="${W}" height="${h}" fill="${col}" opacity=".07"/><rect width="${end}" height="${h}" fill="${col}" opacity=".1"/><g fill="${col}">${r}</g></svg>`;
};
const hrs = '<div class="hrs"><span>0 h</span><span>6 h</span><span>12 h</span><span>18 h</span><span>24 h</span></div>';

/* ---- piezas ---- */
const unl = x => x.metric === 'unlocks';
const amount = (x, v) => unl(x) ? plural(v, 'desbloqueo', 'desbloqueos') : dur(v);
const goalStatus = (g, t) => {
  if (t.s === 'none') return ['mut', 'Reuniendo datos'];
  const left = t.target - t.used;
  if (unl(g)) return [t.s, t.s === 'over' ? '✕ ' + -left + ' de más' : (t.s === 'near' ? '! ' : '✓ ') + (left ? (left === 1 ? 'Queda 1' : 'Quedan ' + left) : 'Al límite')];
  if (t.s === 'over') return ['over', '✕ ' + dur(Math.max(M, -left)) + ' de más'];
  return [t.s, (t.s === 'near' ? '! ' : '✓ ') + (left < M ? 'Al límite' : 'Quedan ' + dur(left))];
};
const meter = (t, cls) => {
  if (!(t.target > 0)) return '';
  const max = Math.max(t.target, t.used), lim = t.target / max * 100;
  return `<div class="meter ${cls}"><u style="width:${Math.min(100, t.used / max * 100)}%"></u>${t.s === 'over' ? `<s style="left:${lim}%"></s>` : ''}</div>`;
};
const goalRow = (g, week) => {
  const [c, txt] = goalStatus(g, g.today), t = g.today;
  return `<button class="goal" data-go="goal" data-id="${esc(g.id)}">
    <div class="row"><span class="nm">${esc(g.name)}</span><span class="st ${c}">${txt}</span></div>
    ${meter(t, c)}
    <div class="row sm mut"><span>${t.target > 0 ? (unl(g) ? t.used : dur(t.used)) + ' de ' + amount(g, t.target) : 'Hace falta un día completo para calcular tu media'}</span><span>${g.streak ? 'Racha de ' + plural(g.streak, 'día', 'días') : ''}</span></div>
    ${week ? `<div class="week">${g.week.map((w, i) => `<div class="${i === 6 ? 't ' : ''}"><span class="${w.s === 'none' ? 'mut' : w.s}" aria-label="${short(w.d)}: ${{ ok: 'cumplido', near: 'cerca del límite', over: 'superado', none: 'sin datos' }[w.s]}">${w.s === 'over' ? CROSS : w.s === 'none' || i === 6 ? '' : TICK}</span>${wd(w.d)}</div>`).join('')}</div>
    <p class="sm mut" style="margin-top:8px">${g.mode === 'beat' ? (g.pct ? `Un ${g.pct} % menos que tu media de 7 días` : 'No superar tu media de 7 días') : 'Límite fijo de ' + amount(g, unl(g) ? g.n : g.min * M) + ' al día'}${g.done ? `. Cumplido ${g.met} de ${plural(g.done, 'día', 'días')}, mejor racha: ${g.best}` : ''}.</p>` : ''}
  </button>`;
};
const appRows = (list, max) => list.map(x => `<button class="app" data-go="app" data-id="${esc(x.p)}">${ic(x.p)}<span style="min-width:0"><span class="nm" style="display:block">${esc(name(x.p))}</span><span class="thin" style="display:block;width:${x.ms / max * 100}%"></span></span><span class="tm">${dur(x.ms)}</span></button>`).join('');
const appList = d => {
  const all = rank(d), main = all.filter(x => x.ms >= M), rest = all.filter(x => x.ms < M && x.ms > 0);
  if (!all.length) return '<p class="mut" style="padding:12px 0">Sin uso registrado este día.</p>';
  const show = allApps ? all.filter(x => x.ms > 0) : main.slice(0, 8), more = main.length + rest.length - show.length;
  return appRows(show, all[0].ms || 1) + (more > 0 ? `<button class="link" data-act="all">Ver ${plural(more, 'app más', 'apps más')}</button>` : '');
};
const chart = (dates, val, pick, limit) => {
  const v = dates.map(val), top = Math.max(...v, limit || 0, 10 * M);
  const steps = [5, 10, 15, 30, 60, 120, 180, 240, 360].map(x => x * M), st = steps.find(s => top / s <= 3) || 480 * M, max = Math.max(top, st) * 1.04;
  let g = ''; for (let y = st; y <= max; y += st) g += `<div class="g" style="bottom:${y / max * 100}%"><span>${dur(y).replace(' min', st % (60 * M) ? 'm' : ' min')}</span></div>`;
  return `<div class="chart">${g}<div class="bars">${dates.map((d, i) => `<button data-act="pick" data-id="${d}" aria-pressed="${d === pick}" aria-label="${long(d)}: ${day(d) ? dur(v[i]) : 'sin datos'}"><i style="height:${v[i] / max * 100}%"></i></button>`).join('')}</div>${limit ? `<div class="lim" style="bottom:${limit / max * 100}%"></div>` : ''}</div>
  ${dates.length <= 14 ? `<div class="xl">${dates.map(d => `<span>${wd(d)}</span>`).join('')}</div>` : `<div class="xl ends"><span>${short(dates[0])}</span><span>${short(dates[dates.length >> 1])}</span><span>Hoy</span></div>`}`;
};
const lastDays = n => Array.from({ length: n }, (_, i) => back(S.today, n - 1 - i));

/* ---- pantallas ---- */
const V = {
  hoy() {
    const t = total(S.today), diff = t - S.avgNow, u = day(S.today) ? day(S.today).u : 0;
    const cmp = S.avgNow < 0 ? '' : Math.abs(diff) < 5 * M ? 'Más o menos lo habitual a esta hora.' : `${dur(Math.abs(diff))} ${diff < 0 ? 'menos' : 'más'} de lo habitual a esta hora.`;
    return `<header><p>${long(S.today)}</p><h1 class="big">${big(t)}</h1><p><b>${cmp}</b> ${u ? 'Has desbloqueado el móvil ' + plural(u, 'vez', 'veces') + '.' : ''}</p>
      <div class="tape">${tape(S.today, null, 44, '#1d2a33')}${hrs}</div></header>
    <section><div class="head"><h2>Objetivos</h2></div>${S.goals.length ? S.goals.map(g => goalRow(g)).join('') : `<p class="mut" style="margin-bottom:14px">Aún no tienes ninguno. Elige una app o un grupo y ponle un límite diario.</p>${newBtns()}`}</section>
    <section><h2>En qué se ha ido</h2>${appList(S.today)}</section>`;
  },
  objetivos() {
    return `<header><h1>Objetivos</h1></header>
    <section style="padding-top:12px">${S.goals.map(g => goalRow(g, true)).join('') || '<p class="mut" style="padding:8px 0 16px">Un objetivo puede ser un límite fijo o batir tu propia media. Puede medir el tiempo de una app, de varias o de todo el móvil, o cuántas veces lo desbloqueas.</p>'}</section>
    <section style="padding-top:12px">${newBtns()}</section>
    <section><h2>Avisos</h2>
      <button class="sw" role="switch" aria-checked="${S.notify && S.notifPerm}" data-act="notify"><span>Avisarme al 80 % y al superar el límite</span><em></em></button>
      ${S.notify && !S.notifPerm ? '<p class="sm over">Android tiene bloqueadas las notificaciones de Rato. Actívalas para recibir los avisos.</p>' : ''}
    </section>
    <section><h2>Tus datos</h2><p class="mut" style="margin-top:6px">Se guardan solo en este móvil. Rato no tiene permiso para usar internet ni copia nada a la nube, así que al desinstalarla se borra el historial.</p><p class="mut" style="margin-top:10px">Versión ${esc(A.version())}</p></section>`;
  },
  historial() {
    const ds = lastDays(range), known = ds.filter(day);
    if (!sel || !ds.includes(sel)) sel = S.today;
    const a = avg(1, range), b = avg(range + 1, range * 2), pc = a && b && b.n >= range / 2 && b.ms ? Math.round((a.ms / b.ms - 1) * 100) : null;
    return `<header><h1>Historial</h1></header>
    <section style="padding-top:16px"><div class="seg">${[7, 30, 90].map(n => `<button data-act="range" data-id="${n}" aria-pressed="${n === range}">${n} días</button>`).join('')}</div>
      <div class="facts" style="margin-top:18px"><div><div class="num">${a ? dur(a.ms) : 'Sin datos'}</div><span class="sm mut">de media al día</span></div>
      ${pc === null ? '' : `<div><div class="num">${pc === 0 ? 'Igual' : Math.abs(pc) + ' % ' + (pc < 0 ? 'menos' : 'más')}</div><span class="sm mut">que los ${range} días anteriores</span></div>`}</div>
      ${chart(ds, d => total(d), sel)}
      ${known.length < range ? `<p class="sm mut" style="margin-top:10px">Hay datos de ${plural(known.length, 'día', 'días')}. Android solo conserva los últimos; a partir de ahora Rato guarda los suyos.</p>` : ''}</section>
    <section><div class="head"><h2>${sel === S.today ? 'Hoy' : long(sel)}</h2><b>${dur(total(sel))}</b></div>${day(sel) && day(sel).u ? `<p class="sm mut">${plural(day(sel).u, 'desbloqueo', 'desbloqueos')}</p>` : ''}${appList(sel)}</section>`;
  },
  app(p) {
    const ds = lastDays(14), a = avg(1, 7, [p]), t = day(S.today) && day(S.today).a[p] || [0, 0];
    const gs = S.goals.filter(g => g.apps.includes(p)), own = gs.find(g => g.apps.length === 1 && g.today.target > 0);
    const w = lastDays(7).reverse().filter(day);
    return `<header>${backBtn}<div style="display:flex;gap:14px;align-items:center">${ic(p)}<h1>${esc(name(p))}</h1></div></header>
    <section><div class="facts"><div><div class="num">${dur(t[0])}</div><span class="sm mut">hoy</span></div>${a ? `<div><div class="num">${dur(a.ms)}</div><span class="sm mut">media diaria, 7 días</span></div>` : ''}<div><div class="num">${t[1]}</div><span class="sm mut">${t[1] === 1 ? 'vez abierta hoy' : 'veces abierta hoy'}</span></div></div></section>
    <section><h2>Cuándo la usas</h2><div class="raster">${w.map(d => `<span>${d === S.today ? 'Hoy' : wd(d) + ' ' + D(d).getDate()}</span>${tape(d, [p], 18, 'var(--ink)')}`).join('')}<span></span>${hrs.replace('hrs"', 'hrs" style="margin:0"')}</div></section>
    <section><h2>Últimos 14 días</h2>${own ? `<p class="sm mut">La línea roja es tu límite de hoy, ${dur(own.today.target)}.</p>` : ''}${chart(ds, d => total(d, [p]), sel, own && own.today.target)}${sel && ds.includes(sel) ? `<p style="margin-top:12px"><b>${long(sel)}:</b> ${day(sel) ? dur(total(sel, [p])) : 'sin datos'}</p>` : ''}</section>
    <section class="foot">${gs.length ? `<h2>Sus objetivos</h2>${gs.map(g => goalRow(g)).join('')}` : ''}${own ? '' : `<button class="btn" data-act="new" data-id="${esc(p)}">Poner un objetivo</button>`}</section>`;
  },
  goal() {
    const f = form, u = unl(f), whole = f.apps[0] === '*', a = formAvg(), ready = u || f.apps.length;
    const beat = !a ? 0 : u ? Math.max(5, Math.floor(Math.floor(a.ms) * (100 - f.pct) / 100)) : Math.max(5 * M, Math.floor(a.ms * (100 - f.pct) / 100 / M) * M);
    return `<header>${backBtn}<h1>${f.id ? 'Editar objetivo' : 'Nuevo objetivo'}</h1></header>
    <section>${f.id ? '' : `<div class="seg" role="radiogroup" aria-label="Qué medir" style="margin-bottom:14px"><button role="radio" aria-checked="${!u}" data-act="metric" data-id="time">Tiempo de uso</button><button role="radio" aria-checked="${u}" data-act="metric" data-id="unlocks">Desbloqueos</button></div>`}
      ${u ? '<p>Cuenta cada vez que desbloqueas el móvil.</p>' : `<button class="sw" role="switch" aria-checked="${whole}" data-act="whole"><span><b>Todo el móvil</b></span><em></em></button>
      ${whole ? '' : `<button class="btn alt" data-go="pick">${f.apps.length ? 'Cambiar apps' : 'Elegir apps'}</button>${f.apps.length ? `<p style="margin-top:10px">${f.apps.map(p => esc(name(p))).join(', ')}</p>` : ''}`}`}
      ${ready ? `<p class="mut" style="margin-top:10px">${a ? `Tu media de los últimos ${plural(a.n, 'día', 'días')}: <b>${amount(f, u ? Math.floor(a.ms) : a.ms)}</b> al día.` : 'Todavía no hay días completos para calcular tu media.'}</p>` : ''}</section>
    <section><label class="f" for="nm">Nombre</label><input class="inp" id="nm" maxlength="40" autocomplete="off" value="${esc(f.name)}" placeholder="Por ejemplo, Vídeo y redes"></section>
    <section><div class="seg" role="radiogroup" aria-label="Tipo de objetivo"><button role="radio" aria-checked="${f.mode === 'limit'}" data-act="mode" data-id="limit">Límite fijo</button><button role="radio" aria-checked="${f.mode === 'beat'}" data-act="mode" data-id="beat">Batir mi media</button></div>
      ${f.mode === 'limit' ? `<div class="step"><button data-act="dec" aria-label="5 menos">−</button><input id="min" type="number" inputmode="numeric" min="1" max="${maxOf()}" value="${f[key()]}" aria-label="${u ? 'Desbloqueos' : 'Minutos'} al día"><button data-act="inc" aria-label="5 más">+</button></div><p class="mut" style="text-align:center;margin-top:8px" id="minl">${minLabel()}</p>`
      : `<div class="seg" role="radiogroup" aria-label="Cuánto reducir" style="margin-top:14px">${[0, 10, 20, 30].map(n => `<button role="radio" aria-checked="${f.pct === n}" data-act="pct" data-id="${n}">${n ? '−' + n + ' %' : 'Igualar'}</button>`).join('')}</div><p class="mut" style="margin-top:12px">${a ? `Hoy serían <b>${amount(f, beat)}</b>. ` : ''}Se recalcula cada día con tus 7 días anteriores: si bajas, el límite baja contigo.</p>`}</section>
    <section class="foot"><button class="btn" data-act="save"${ready ? '' : ' disabled'}>Guardar objetivo</button>${f.id ? `<button class="btn alt over" data-act="del">${f.sure ? 'Toca otra vez para eliminarlo' : 'Eliminar objetivo'}</button>` : ''}</section>`;
  },
  pick() {
    const q = (form.q || '').toLowerCase(), a = {};
    for (const p of S.apps) { const x = avg(1, 7, [p]); a[p] = x ? x.ms : 0; }
    const list = S.apps.filter(p => name(p).toLowerCase().includes(q)).sort((x, y) => a[y] - a[x]);
    return `<header style="position:sticky;top:0;z-index:2">${backBtn}<div class="row" style="align-items:center"><h1>Elegir apps</h1><button class="btn dk" style="width:auto;min-height:44px" data-act="back">Listo${form.apps.length ? ' (' + form.apps.length + ')' : ''}</button></div></header>
    <section style="padding-top:16px"><input class="inp" id="q" type="search" placeholder="Buscar" aria-label="Buscar app" value="${esc(form.q || '')}" autocomplete="off"></section>
    <section class="foot" style="padding-top:8px" id="plist">${list.map(p => `<button class="pick" role="checkbox" aria-checked="${form.apps.includes(p)}" data-act="toggle" data-id="${esc(p)}">${ic(p)}<span style="min-width:0">${esc(name(p))}<br><span class="sm mut">${a[p] ? dur(a[p]) + ' al día' : 'Sin uso reciente'}</span></span><span class="box">${TICK}</span></button>`).join('') || '<p class="mut">Ninguna app coincide.</p>'}</section>`;
  }
};
const backBtn = '<div><button class="back" data-act="back"><svg width="20" height="20" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="2.5" aria-hidden="true"><path d="M12.5 3.5L6 10l6.5 6.5"/></svg>Volver</button></div>';
const key = () => unl(form) ? 'n' : 'min', maxOf = () => unl(form) ? 999 : 1440;
const formAvg = () => unl(form) ? avgUnl(1, 7) : form.apps.length ? avg(1, 7, form.apps) : null;
const minLabel = () => { if (unl(form)) return 'desbloqueos al día'; const m = +form.min; return m >= 60 ? 'minutos al día, o sea ' + dur(m * M) : 'minutos al día'; };
const FUN = /youtube|instagram|musically|tiktok|facebook\.katana|twitter|threads|barcelona|reddit|twitch|netflix|snapchat|pinterest|disney|primevideo|avod/i;
const preset = () => S.apps.filter(p => FUN.test(p) && !/music(?!ally)|studio|kids/i.test(p));
const newBtns = () => `${!S.goals.length && preset().length ? `<button class="btn" data-act="preset">Limitar vídeo y redes</button><button class="btn alt" data-act="new">Otro objetivo</button>` : '<button class="btn" data-act="new">Nuevo objetivo</button>'}`;

const welcome = () => `<div class="welcome"><h1>Rato necesita permiso para leer tu tiempo de uso</h1>
  <p>Android ya lo mide. Rato solo lo lee y lo guarda en este móvil: no puede conectarse a internet.</p>
  <button class="btn dk" data-act="grant">Abrir acceso al uso</button>
  <p>Busca <b>Rato</b> en la lista, activa el permiso y vuelve aquí.</p>
  <details><summary>El interruptor sale gris o dice «ajuste restringido»</summary>
  <ol><li>Primero intenta activarlo, aunque Android lo bloquee.</li><li>Abre la información de la app con el botón de abajo.</li><li>Toca los tres puntos de arriba y elige «Permitir ajustes restringidos».</li><li>Vuelve y activa el acceso al uso.</li></ol>
  <button class="btn alt" style="color:#1d2a33;box-shadow:inset 0 0 0 1.5px #1d2a33" data-act="info">Abrir información de la app</button></details></div>`;

/* ---- pintar y navegar ---- */
const NAV = [['hoy', 'Hoy', '<path d="M1 5h3v12H1zM6 5h5v12H6zM13 5h2v12h-2zM18 2h3v18h-3z"/>'], ['objetivos', 'Objetivos', '<path d="M1 9h14v4H1zM18 3h3v16h-3z"/>'], ['historial', 'Historial', '<path d="M2 11h4v8H2zM9 6h4v13H9zM16 2h4v17h-4z"/>']];
function draw(keep) {
  const m = $('#app'), pg = $('#page'), top = stack[stack.length - 1];
  if (!S) { m.innerHTML = '<div class="welcome"></div>'; return; }
  if (!S.perm) { stack = []; pg.hidden = $('#nav').hidden = true; m.innerHTML = welcome(); return; }
  const y = m.scrollTop, py = pg.scrollTop;
  m.innerHTML = V[tab](); m.scrollTop = keep ? y : 0;
  $('#nav').hidden = false;
  $('#nav').innerHTML = NAV.map(([k, l, i]) => `<button data-act="tab" data-id="${k}"${k === tab ? ' aria-current="page"' : ''}><svg viewBox="0 0 22 22" aria-hidden="true">${i}</svg>${l}</button>`).join('');
  pg.hidden = !top;
  if (top) { pg.innerHTML = V[top.v](top.id); pg.scrollTop = keep ? py : top.y || 0; } else pg.innerHTML = '';
  loadIcons();
}
const push = (v, id) => { if (stack.length) stack[stack.length - 1].y = $('#page').scrollTop; sel = null; stack.push({ v, id }); draw2(); };
// Al abrir o cerrar una página, la pestaña de debajo conserva su posición
const draw2 = () => { const m = $('#app'), y = m.scrollTop; draw(); m.scrollTop = y; };
const pop = () => { if (!stack.length) return false; stack.pop(); draw2(); return true; };
const toast = t => { const e = $('#toast'); e.textContent = t; e.classList.add('on'); clearTimeout(toast.t); toast.t = setTimeout(() => e.classList.remove('on'), 2600); };
const autoName = () => {
  if (form.named) return;
  form.name = unl(form) ? 'Desbloqueos' : form.apps[0] === '*' ? 'Todo el móvil' : form.apps.length === 1 ? name(form.apps[0]) : form.apps.length && preset().length === form.apps.length && form.apps.every(p => preset().includes(p)) ? 'Vídeo y redes' : form.apps.slice(0, 2).map(name).join(' y ') + (form.apps.length > 2 ? ' y más' : '');
};
const suggest = () => { if (form.touched || form.id) return; const a = formAvg(); if (a && unl(form)) form.n = Math.max(5, Math.round(a.ms * .8 / 5) * 5); else if (a) form.min = Math.max(5, Math.round(a.ms * .8 / M / 5) * 5); };
const newForm = apps => { form = { metric: 'time', apps, name: '', mode: 'limit', min: 30, n: 40, pct: 10 }; autoName(); suggest(); push('goal'); };
const setMin = v => { const k = key(); form[k] = Math.min(maxOf(), Math.max(1, v)); form.touched = 1; $('#min').value = form[k]; $('#minl').textContent = minLabel(); };

const ACT = {
  tab: id => { tab = id; sel = null; allApps = false; draw(); },
  back: pop,
  all: () => { allApps = true; draw(1); },
  range: id => { range = +id; allApps = false; draw(1); },
  pick: id => { sel = id; allApps = false; draw(1); },
  new: id => newForm(id ? [id] : []),
  preset: () => newForm(preset()),
  notify: () => { const on = !(S.notify && S.notifPerm); S.notify = on; draw(1); A.setNotify(on); },
  grant: () => A.openUsageAccess(), info: () => A.openAppInfo(),
  whole: () => { form.apps = form.apps[0] === '*' ? [] : ['*']; autoName(); suggest(); draw(1); },
  toggle: id => { const i = form.apps.indexOf(id); i < 0 ? form.apps.push(id) : form.apps.splice(i, 1); autoName(); suggest(); draw(1); },
  metric: id => { form.metric = id; form.touched = 0; autoName(); suggest(); draw(1); },
  mode: id => { form.mode = id; draw(1); },
  pct: id => { form.pct = +id; draw(1); },
  dec: () => { const v = +form[key()]; setMin(v % 5 ? Math.floor(v / 5) * 5 : v - 5); },
  inc: () => { const v = +form[key()]; setMin(v % 5 ? Math.ceil(v / 5) * 5 : v + 5); },
  save: () => {
    if (!form.apps.length && !unl(form)) return;
    form.name = form.name.trim(); if (!form.name) { form.named = 0; autoName(); }
    const whole = (v, max) => Math.min(max, Math.max(1, Math.round(+v) || 1));
    A.saveGoal(JSON.stringify({ metric: form.metric, n: whole(form.n, 999), id: form.id || '', name: form.name, apps: form.apps, mode: form.mode, min: whole(form.min, 1440), pct: form.pct }));
    pop(); toast('Objetivo guardado');
  },
  del: () => { if (!form.sure) { form.sure = 1; draw(1); return; } A.deleteGoal(form.id); pop(); toast('Objetivo eliminado'); }
};
document.addEventListener('click', e => {
  const b = e.target.closest('button'); if (!b || b.disabled) return;
  const { act, go, id } = b.dataset;
  if (act) ACT[act](id);
  else if (go === 'goal') { const g = S.goals.find(x => x.id === id); form = { id, metric: g.metric, n: g.n || 40, name: g.name, named: 1, apps: g.apps.slice(), mode: g.mode, min: g.min || 30, pct: g.pct }; push('goal'); }
  else if (go) push(go, id);
});
document.addEventListener('input', e => {
  const t = e.target;
  if (t.id === 'nm') { form.name = t.value; form.named = !!t.value; }
  if (t.id === 'min') { form[key()] = t.value; form.touched = 1; $('#minl').textContent = minLabel(); }
  if (t.id === 'q') { form.q = t.value; const c = document.createElement('div'); c.innerHTML = V.pick(); $('#plist').innerHTML = c.querySelector('#plist').innerHTML; loadIcons(); }
});
document.addEventListener('scroll', loadIcons, true);

window.rato = {
  onState() {
    const s = A.state(); if (!s) return;
    S = JSON.parse(s);
    // No repintar un formulario a medias: solo se actualizan los datos
    if (stack.some(x => x.v === 'goal') && S.perm) return;
    draw(1);
  },
  insets(t, b) { document.documentElement.style.setProperty('--top', t + 'px'); document.documentElement.style.setProperty('--bot', b + 'px'); },
  back: pop
};
document.documentElement.classList.toggle('dark', A.dark());
rato.insets(...A.insets().split(','));
draw(); rato.onState();
// Con la app abierta, al día cada minuto
setInterval(() => { if (!document.hidden) A.refresh(); }, 60000);
