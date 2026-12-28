'use strict';
document.body.dataset.os = window.sasri.platform;
const S = window.sasri;
const $ = (s, el = document) => el.querySelector(s);
const esc = s => String(s == null ? '' : s).replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const ICON = {
  dl: '<svg viewBox="0 0 24 24"><path d="M12 4v11M7 10l5 5 5-5M5 20h14"/></svg>',
  pause: '<svg viewBox="0 0 24 24" style="fill:currentColor;stroke:none"><rect x="7" y="5" width="3.5" height="14" rx="1"/><rect x="13.5" y="5" width="3.5" height="14" rx="1"/></svg>',
  play: '<svg viewBox="0 0 24 24" style="fill:currentColor;stroke:none"><path d="M8 5v14l11-7z"/></svg>',
  retry: '<svg viewBox="0 0 24 24"><path d="M20 12a8 8 0 1 1-2.3-5.7M20 4v5h-5"/></svg>',
  x: '<svg viewBox="0 0 24 24"><path d="M6 6l12 12M18 6L6 18"/></svg>',
  folder: '<svg viewBox="0 0 24 24"><path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"/></svg>',
  trash: '<svg viewBox="0 0 24 24"><path d="M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13"/></svg>',
  power: '<svg viewBox="0 0 24 24"><path d="M12 3v8M6.3 6.3a8 8 0 1 0 11.4 0"/></svg>',
  video: '<svg viewBox="0 0 24 24"><rect x="3" y="5" width="18" height="14" rx="2"/><path d="M10 9l5 3-5 3z"/></svg>',
  music: '<svg viewBox="0 0 24 24"><path d="M9 18V6l10-2v12"/><circle cx="6.5" cy="18" r="2.5"/><circle cx="16.5" cy="16" r="2.5"/></svg>',
  image: '<svg viewBox="0 0 24 24"><rect x="3" y="4" width="18" height="16" rx="2"/><circle cx="8.5" cy="9.5" r="1.5"/><path d="M4 18l5-5 3 3 4-4 4 4"/></svg>',
  document: '<svg viewBox="0 0 24 24"><path d="M6 3h8l4 4v14H6zM14 3v4h4M9 12h6M9 16h6"/></svg>',
  archive: '<svg viewBox="0 0 24 24"><path d="M4 8h16v12H4zM3 4h18v4H3zM10 12h4"/></svg>',
  app: '<svg viewBox="0 0 24 24"><rect x="4" y="4" width="7" height="7" rx="1.5"/><rect x="13" y="4" width="7" height="7" rx="1.5"/><rect x="4" y="13" width="7" height="7" rx="1.5"/><rect x="13" y="13" width="7" height="7" rx="1.5"/></svg>',
  torrent: '<svg viewBox="0 0 24 24"><circle cx="12" cy="5" r="2"/><circle cx="5" cy="18" r="2"/><circle cx="19" cy="18" r="2"/><path d="M11 7l-5 9M13 7l5 9M7 18h10"/></svg>',
  file: '<svg viewBox="0 0 24 24"><path d="M6 3h8l4 4v14H6zM14 3v4h4"/></svg>',
  check: '<svg viewBox="0 0 24 24"><path d="M5 12l5 5 9-10"/></svg>',
  plus: '<svg viewBox="0 0 24 24"><path d="M12 5v14M5 12h14"/></svg>',
  search: '<svg viewBox="0 0 24 24"><circle cx="11" cy="11" r="7"/><path d="M20 20l-4-4"/></svg>',
  hide: '<svg viewBox="0 0 24 24"><path d="M3 3l18 18M10.6 6.1A10 10 0 0 1 12 6c5 0 9 6 9 6a17 17 0 0 1-3 3.6M6.6 6.6A17 17 0 0 0 3 12s4 6 9 6a9 9 0 0 0 4.4-1.1"/></svg>',
  link: '<svg viewBox="0 0 24 24"><path d="M10 14a5 5 0 0 0 7 0l3-3a5 5 0 0 0-7-7l-1 1M14 10a5 5 0 0 0-7 0l-3 3a5 5 0 0 0 7 7l1-1"/></svg>',
};
const fmtSize = b => { if (!b || b <= 0) return '—'; const u = ['B', 'KB', 'MB', 'GB', 'TB']; let i = 0; while (b >= 1024 && i < 4) { b /= 1024; i++; } return (i < 2 ? b.toFixed(0) : b.toFixed(1)) + ' ' + u[i]; };
const fmtSpeed = b => b > 0 ? fmtSize(b) + '/s' : '';
const fmtEta = s => s < 0 ? '' : s < 60 ? `${s} s left` : s < 3600 ? `${Math.floor(s / 60)} min ${s % 60} s left` : `${Math.floor(s / 3600)} h ${Math.floor(s % 3600 / 60)} min left`;
const kindOf = (name, it) => {
  if (it && it.torrent && it.status !== 'done') return 'torrent';
  const e = String(name || '').split('.').pop().toLowerCase();
  if (['mp4', 'mkv', 'webm', 'mov', 'm4v'].includes(e)) return 'video';
  if (['mp3', 'm4a', 'opus', 'flac', 'wav', 'aac'].includes(e)) return 'music';
  if (['jpg', 'jpeg', 'png', 'gif', 'webp', 'heic'].includes(e)) return 'image';
  if (['dmg', 'pkg', 'apk', 'exe', 'app'].includes(e)) return 'app';
  if (['zip', 'rar', '7z', 'tar', 'gz', 'iso'].includes(e)) return 'archive';
  if (['pdf', 'doc', 'docx', 'xls', 'xlsx', 'ppt', 'pptx', 'txt', 'epub', 'pages', 'key', 'numbers'].includes(e)) return 'document';
  return it && it.torrent ? 'torrent' : 'file';
};
const glyph = k => `<div class="glyph k-${k}">${ICON[k]}</div>`;
const sw = (on, label, attr) => `<button class="sw ${on ? 'on' : ''}" role="switch" aria-checked="${!!on}" aria-label="${label}" ${attr}></button>`;
function toast(t) { const el = $('#toast'); el.textContent = t; el.classList.remove('hidden'); clearTimeout(toast.t); toast.t = setTimeout(() => el.classList.add('hidden'), 2600); }

const st = { page: 'home', items: [], prefs: {}, mode: 'link', link: '', magnet: '', many: '', libFilter: 'all', libQ: '', vpn: { state: 'off', progress: 0, message: '' }, tools: {}, disk: { free: 0, total: 0 } };

// ---------- navigation ----------
function go(p) {
  st.page = p;
  document.body.dataset.page = p;
  document.documentElement.style.setProperty('--hue', `var(--${{ home: 'teal', browser: 'sky', library: 'saffron', vpn: 'sage', settings: 'copper' }[p]})`);
  document.querySelectorAll('.page').forEach(x => x.classList.toggle('show', x.id === 'page-' + p));
  document.querySelectorAll('.nav').forEach(x => x.classList.toggle('on', x.dataset.go === p));
  if (p === 'browser' && !Tabs.list.length) Tabs.add(false);
  render();
}
document.querySelectorAll('[data-go]').forEach(el => el.addEventListener('click', () => go(el.dataset.go)));
$('#page-home').addEventListener('scroll', e => document.body.style.setProperty('--scrolled', Math.min(1, e.target.scrollTop / 400)));

// ---------- HOME ----------
function magnetItem(m) {
  m = m.trim(); if (!m.startsWith('magnet:?')) return null;
  const dn = /[?&]dn=([^&]+)/.exec(m);
  let title = 'Torrent'; if (dn) try { title = decodeURIComponent(dn[1].replace(/\+/g, ' ')); } catch {}
  return { url: m, title, torrent: true, label: 'Torrent' };
}
function startLink() {
  let u = (st.link || '').trim(); if (!u) return;
  if (u.startsWith('magnet:')) { const m = magnetItem(u); if (m) addDownloads(m, () => { st.link = ''; toast('Torrent added to downloads'); renderHome(); }); return; }
  if (!/^https?:/i.test(u)) u = 'https://' + u;
  openSheet(u);
}
function renderHome() {
  const it = st.items, active = it.filter(i => i.status !== 'done'), saved = it.filter(i => i.status === 'done').sort((a, b) => b.finishedAt - a.finishedAt);
  const month = Date.now() - 30 * 864e5;
  const p = st.prefs;
  const act = (id, off, label = 'Download') => `<button class="btn xl" id="${id}" ${off ? 'disabled' : ''}>${ICON.dl}${label}</button>`;
  const modeBody = st.mode === 'link' ? `
      <div class="row"><div class="input grow">${ICON.link}<input id="linkIn" aria-label="Link" placeholder="Paste a video, file or playlist link" value="${esc(st.link)}" spellcheck="false"><button class="mini" id="pasteBtn">Paste</button></div>${act('goBtn', !st.link.trim())}</div>`
    : st.mode === 'torrent' ? `
      <div class="row"><div class="input grow">${ICON.link}<input id="magIn" aria-label="Magnet link" placeholder="Paste a magnet link" value="${esc(st.magnet)}" spellcheck="false"><button class="mini" id="pasteMag">Paste</button></div><button class="ghost xl" id="torFile">Open .torrent</button>${act('magBtn', !st.magnet.trim().startsWith('magnet:'))}</div>
      <div class="small">Torrents don't go through the VPN. Download only legal content.</div>`
    : `<textarea id="manyIn" aria-label="Links" placeholder="Paste several links, one per line" spellcheck="false">${esc(st.many)}</textarea>
      <div class="row"><span class="small grow">Files download directly. Video pages use your usual quality.</span>${act('manyBtn', false, '<span id="manyLabel">Download</span>')}</div>`;
  const vpn = st.vpn.state, running = it.filter(i => i.status === 'running').length;
  const tab = (m, l) => `<button data-mode="${m}" class="${st.mode === m ? 'on' : ''}">${l}</button>`;
  $('#page-home').innerHTML = `
    <section class="hero">
      <div class="bar-top"><button class="chip" data-go2="vpn"><span class="dot ${vpn === 'on' ? 'on' : vpn === 'connecting' ? 'wait' : ''}"></span>${vpn === 'on' ? 'VPN on' : vpn === 'connecting' ? 'VPN connecting…' : 'VPN off'}</button></div>
      <h1>Your files.<br>One click away.</h1>
      <p class="lead">Links, videos, playlists and torrents, saved in one place.</p>
      <div class="dock g3"><div class="seg">${tab('link', 'Link or file')}${tab('torrent', 'Torrent')}${tab('many', 'Many links')}</div>${modeBody}</div>
      <div class="dock-opts">
        <button class="opt-link" data-go2="settings"><span class="mut">Quality</span>${p.quality ? p.quality + 'p' : 'Best'}</button>
        <button class="opt-link" id="folderChip"><span class="mut">Save to</span>${esc(String(p.folder || '').split(/[\\/]/).pop())}</button>
        <button class="opt-link" data-go2="settings"><span class="mut">At a time</span>${p.maxFiles}</button>
        ${p.speedLimitMB ? `<button class="opt-link" data-go2="settings"><span class="mut">Limit</span>${p.speedLimitMB} MB/s</button>` : ''}
        ${st.tools.state === 'installing' ? `<span class="small">${esc(st.tools.message)}</span>` : st.tools.state === 'error' ? `<span class="small err">${esc(st.tools.message)}</span>` : ''}
      </div>
    </section>
    <div class="below">
      ${active.length ? `<section><div class="list-head"><h2 class="grow">In progress</h2><span class="mut num">${fmtSpeed(active.reduce((s, i) => s + (i.speed || 0), 0))}</span></div><div class="g2 rows">${active.map(activeRow).join('')}</div></section>` : ''}
      ${saved.length ? `<section><div class="list-head"><h2 class="grow">Recently saved</h2><button class="link" data-go2="library">View library</button></div><div class="g2 rows">${saved.slice(0, 4).map(savedRow).join('')}</div></section>` : ''}
      ${!it.length ? `<section class="g2 pad row">${glyph('file')}<div class="grow"><b>Nothing here yet</b><div class="mut">Copy a link anywhere and come back: SaSri pastes it for you. Or open the Browser and click any file.</div></div><button class="ghost" data-go2="browser">Open Browser</button></section>` : ''}
      <section class="g2 stats num">
        <div><b>${running}</b><span class="small">Downloading now</span></div><div><b>${saved.length}</b><span class="small">Saved files</span></div>
        <div><b>${fmtSize(saved.filter(i => i.finishedAt > month).reduce((s, i) => s + (i.total || 0), 0))}</b><span class="small">Downloaded this month</span></div><div><b>${fmtSize(st.disk.free)}</b><span class="small">Free space</span></div>
      </section>
      <div class="small">Download only what you own or have permission to save. Private and copy-protected videos are not supported.</div>
    </div>`;
  bindHome();
}
function activeRow(i) {
  const line = i.status === 'running' ? [i.label, fmtSpeed(i.speed), i.error || fmtEta(i.eta), (i.parts || []).length > 1 ? i.parts.length + ' parts' : ''].filter(Boolean).join(' · ')
    : i.status === 'paused' ? 'Paused' : i.status === 'queued' ? 'Waiting to start' : i.status === 'waiting' ? (i.error || 'Waiting') : (i.error || 'Failed');
  const btn = ['running', 'queued', 'waiting'].includes(i.status) ? `<button class="ib" data-act="pause" data-id="${i.id}" title="Pause">${ICON.pause}</button>`
    : i.status === 'failed' ? `<button class="ib" data-act="resume" data-id="${i.id}" title="Try again">${ICON.retry}</button>` : `<button class="ib" data-act="resume" data-id="${i.id}" title="Resume">${ICON.play}</button>`;
  return `<div>${glyph(kindOf(i.fileName || i.title, i))}<div class="grow">
    <div class="row"><b class="grow clip">${esc(i.title)}</b><span class="small num">${i.total > 0 ? fmtSize(i.done) + ' of ' + fmtSize(i.total) : i.done > 0 ? fmtSize(i.done) : Math.round(i.progress * 100) + '%'}</span></div>
    <div class="bar" style="margin:4px 0"><i style="width:${Math.round(i.progress * 100)}%"></i></div><span class="small num ${i.status === 'failed' ? 'err' : ''}">${esc(line)}</span></div>
    ${btn}<button class="ib" data-act="cancel" data-id="${i.id}" title="Cancel" aria-label="Cancel">${ICON.x}</button></div>`;
}
function savedRow(i) {
  const ext = String(i.fileName || '').includes('.') ? i.fileName.split('.').pop().toUpperCase() : '';
  return `<div data-open="${i.id}">${glyph(kindOf(i.fileName, i))}
    <div class="grow"><b class="clip">${esc(i.fileName || i.title)}</b><span class="small num">${[...new Set([ext, fmtSize(i.total), i.label])].filter(Boolean).join(' · ')}</span></div>
    <button class="ghost" data-act="open" data-id="${i.id}">Open</button><button class="ib" data-act="reveal" data-id="${i.id}" title="Show in folder" aria-label="Show in folder">${ICON.folder}</button></div>`;
}
function bindHome() {
  const h = $('#page-home');
  h.querySelectorAll('[data-mode]').forEach(b => b.onclick = () => { st.mode = b.dataset.mode; renderHome(); });
  h.querySelectorAll('[data-go2]').forEach(b => b.onclick = () => go(b.dataset.go2));
  const li = $('#linkIn');
  if (li) { li.oninput = () => { st.link = li.value; $('#goBtn').disabled = !li.value.trim(); }; li.onkeydown = e => { if (e.key === 'Enter') startLink(); }; $('#goBtn').onclick = startLink; $('#pasteBtn').onclick = async () => { st.link = (await S.clipboard()).trim(); renderHome(); }; }
  const mi = $('#magIn');
  if (mi) {
    mi.oninput = () => { st.magnet = mi.value; $('#magBtn').disabled = !mi.value.trim().startsWith('magnet:'); };
    $('#pasteMag').onclick = async () => { st.magnet = (await S.clipboard()).trim(); renderHome(); };
    $('#magBtn').onclick = () => { const m = magnetItem(st.magnet); if (m) addDownloads(m, () => { st.magnet = ''; toast('Torrent added to downloads'); renderHome(); }); };
    $('#torFile').onclick = async () => { const r = await S.chooseTorrent(); if (r) { S.add({ url: r.path, title: r.name, torrent: true, label: 'Torrent' }); toast('Torrent added to downloads'); } };
  }
  const ma = $('#manyIn');
  if (ma) {
    const links = () => [...new Set((st.many.match(/(https?:\/\/\S+|magnet:\?\S+)/g) || []))];
    const upd = () => { const n = links().length; $('#manyLabel').textContent = n ? `Download ${n} link${n === 1 ? '' : 's'}` : 'Download'; $('#manyBtn').disabled = !n; };
    ma.oninput = () => { st.many = ma.value; upd(); }; upd();
    $('#manyBtn').onclick = () => {
      const l = links().map(u => magnetItem(u) || { url: u, title: u, auto: true });
      if (l.length) addDownloads(l, n => { st.many = ''; toast(n === 1 ? 'Added to downloads' : `${n} added to downloads`); renderHome(); });
    };
  }
  $('#folderChip').onclick = () => S.openFolder();
  bindItemActions(h);
}
function bindItemActions(root) {
  root.querySelectorAll('[data-act]').forEach(b => b.onclick = e => {
    e.stopPropagation();
    const id = b.dataset.id, it = st.items.find(x => x.id === id);
    ({ pause: () => S.pause(id), resume: () => S.resume(id), cancel: () => S.remove(id, false), reveal: () => it && S.reveal(it.path),
      open: () => it && S.openFile(it.path), copy: () => { S.copy(it.url); toast('Link copied'); },
      del: () => { if (confirm('Move this file to the Trash?')) S.remove(id, true); }, forget: () => S.remove(id, false) })[b.dataset.act]();
  });
  root.querySelectorAll('[data-open]').forEach(el => el.ondblclick = () => { const it = st.items.find(x => x.id === el.dataset.open); it && S.openFile(it.path); });
}

// ---------- SAVE SHEET ----------
let sheetRun = 0;
async function openSheet(url, sniffed = [], wc = null) {
  const run = ++sheetRun;
  const panel = $('#sheetPanel');
  $('#sheet').classList.remove('hidden');
  panel.innerHTML = `<div class="row" style="justify-content:center;min-height:120px"><span class="mut">Looking at the link…</span></div>`;
  const p = wc == null ? await S.probe(url) : await S.webProbe(wc, url);
  if (run !== sheetRun) return; // closed, or another link was opened meanwhile
  const head = (t, s, k = 'file') => `<div class="row">${glyph(k)}<div class="grow"><h2 class="clip">${esc(t)}</h2>${s ? `<span class="small">${esc(s)}</span>` : ''}</div><button class="ib" id="shClose" aria-label="Close">${ICON.x}</button></div>`;
  const done = n => { st.link = ''; closeSheet(); toast(n === 1 ? 'Added to downloads' : `${n} downloads added`); if (st.page !== 'browser') go('home'); };
  const note = `<div class="small">Save only what you own or have permission to keep.</div>`;
  if (p.kind === 'direct') {
    const h = p.head;
    panel.innerHTML = head(h.fileName, [h.size > 0 ? fmtSize(h.size) : 'Size unknown', h.ranges && !p.web ? `up to ${st.prefs.connections} connections` : ''].filter(Boolean).join(' · '), kindOf(h.fileName))
      + `<button class="btn" id="shGo">${ICON.dl}Download</button>` + note;
    $('#shGo').onclick = async () => { if (p.web && await S.webDownload(wc, p.url)) { closeSheet(); return; } addDownloads({ url: p.url, title: h.fileName, fileName: h.fileName, total: h.size, label: fmtSize(h.size) }, done); };
  } else if (p.kind === 'video') {
    const vids = p.options.filter(o => !o.audioOnly), pref = st.prefs.quality;
    let pick = (pref > 0 ? vids.find(o => o.height > 0 && o.height <= pref) : vids[0]) || vids[vids.length - 1] || p.options[0];
    let subs = false, trim = false;
    const draw = () => {
      panel.innerHTML = head(p.title, [p.site, p.duration ? Math.floor(p.duration / 60) + ':' + String(Math.round(p.duration % 60)).padStart(2, '0') : ''].filter(Boolean).join(' · '), 'video')
        + `<div class="options">` + p.options.map((o, n) => `<button class="opt ${o === pick ? 'on' : ''}" data-o="${n}"><span class="r"></span><b>${esc(o.label)}</b><span class="small num">${o.size > 0 ? '≈ ' + fmtSize(o.size) : ''}</span></button>`).join('') + `</div>`
        + (p.hasSubs && !pick.audioOnly ? `<div class="setrow"><span class="grow">Subtitles <span class="small">(${esc(st.prefs.subsLang)})</span></span>${sw(subs, 'Subtitles', 'id="swSubs"')}</div>` : '')
        + `<div class="setrow"><span class="grow">Trim a clip <span class="small">save only part of the video</span></span>${sw(trim, 'Trim a clip', 'id="swTrim"')}</div>`
        + (trim ? `<div class="row"><span class="mut">From</span><div class="input sm"><input id="tFrom" value="0:00"></div><span class="mut">To</span><div class="input sm"><input id="tTo" value="0:30"></div></div>` : '')
        + `<button class="btn" id="shGo">${ICON.dl}Download${pick.size > 0 && !trim ? ' · ≈ ' + fmtSize(pick.size) : ''}</button>` + note;
      panel.querySelectorAll('[data-o]').forEach(el => el.onclick = () => { pick = p.options[+el.dataset.o]; draw(); });
      const ss = $('#swSubs'); if (ss) ss.onclick = () => { subs = !subs; draw(); };
      $('#swTrim').onclick = () => { trim = !trim; draw(); };
      $('#shClose').onclick = closeSheet;
      $('#shGo').onclick = () => {
        addDownloads({ url: p.url, title: p.title, site: true, format: pick.format, audioOnly: pick.audioOnly, subs, trimFrom: trim ? $('#tFrom').value : null, trimTo: trim ? $('#tTo').value : null, label: pick.audioOnly ? 'MP3' : pick.label, total: pick.size }, done);
      };
    };
    draw(); return;
  } else if (p.kind === 'playlist') {
    const picked = new Set(p.entries.map(e => e.url)); let q = st.prefs.quality || 1080;
    const draw = () => {
      panel.innerHTML = head(p.title, `${p.entries.length} videos`, 'video')
        + `<div class="chips">${[[0, 'Best'], [1080, '1080p'], [720, '720p'], [-1, 'MP3']].map(([v, l]) => `<button class="chip ${q === v ? 'sel' : ''}" data-q="${v}">${l}</button>`).join('')}<span class="grow"></span><button class="chip" id="selAll">${picked.size === p.entries.length ? 'Clear all' : 'Select all'}</button></div>`
        + `<div class="list">${p.entries.map((e, n) => `<label><input type="checkbox" data-e="${n}" ${picked.has(e.url) ? 'checked' : ''}> ${n + 1}. ${esc(e.title)}</label>`).join('')}</div>`
        + `<button class="btn" id="shGo" ${picked.size ? '' : 'disabled'}>${ICON.dl}Download ${picked.size} ${picked.size === 1 ? 'video' : 'videos'}</button>` + note;
      panel.querySelectorAll('[data-q]').forEach(b => b.onclick = () => { q = +b.dataset.q; draw(); });
      $('#selAll').onclick = () => { if (picked.size === p.entries.length) picked.clear(); else p.entries.forEach(e => picked.add(e.url)); draw(); };
      panel.querySelectorAll('[data-e]').forEach(c => c.onchange = () => { const u = p.entries[+c.dataset.e].url; c.checked ? picked.add(u) : picked.delete(u); draw(); });
      $('#shClose').onclick = closeSheet;
      $('#shGo').onclick = () => {
        const fmt = q > 0 ? `bv*[height<=${q}]+ba/b[height<=${q}]/b` : 'bv*+ba/b', label = q === -1 ? 'MP3' : q === 0 ? 'Best' : q + 'p';
        const list = p.entries.filter(e => picked.has(e.url)).map(e => ({ url: e.url, title: e.title, site: true, format: fmt, audioOnly: q === -1, label }));
        addDownloads(list, done);
      };
    };
    draw(); return;
  } else {
    panel.innerHTML = head(sniffed.length ? 'Media on this page' : 'Nothing to save here', null, sniffed.length ? 'video' : 'file') + (sniffed.length ? `<div class="list">` + sniffed.map((f, n) => `<div class="setrow"><span class="grow clip">${esc(f.split('?')[0].split('/').pop())}</span><button class="ghost" data-s="${n}">Save</button></div>`).join('') + `</div>` : `<div class="mut">${esc(p.message)}</div>`)
      + `<button class="ghost" id="shOk">Close</button>`;
    panel.querySelectorAll('[data-s]').forEach(b => b.onclick = async () => { const f = sniffed[+b.dataset.s], title = f.split('?')[0].split('/').pop();
      if (/\.m3u8(\?|$)/i.test(f)) addDownloads({ url: f, title, site: true, label: 'Video' }, done); // a stream playlist: the video engine joins its parts
      else if (wc != null && await S.webDownload(wc, f)) { closeSheet(); return; }
      else addDownloads({ url: f, title }, done); });
    $('#shOk').onclick = closeSheet;
  }
  const c = $('#shClose'); if (c) c.onclick = closeSheet;
}
let sheetClosed = null; // told once when the sheet goes away without an answer
function closeSheet() { sheetRun++; $('#sheet').classList.add('hidden'); const f = sheetClosed; sheetClosed = null; if (f) f(); }
function openPanel(html, onClose) {
  if (sheetClosed) closeSheet();
  sheetRun++; sheetClosed = onClose || null;
  $('#sheetPanel').innerHTML = html; $('#sheet').classList.remove('hidden');
  const c = $('#shClose'); if (c) c.onclick = closeSheet;
}
/** "You already have this file": answer(true) downloads it again, answer(false) keeps the one there is. */
function askDuplicate(name, have, answer) {
  const saved = have.state === 'saved';
  const reply = again => { sheetClosed = null; closeSheet(); answer(again); };
  openPanel(`<div class="row">${glyph(kindOf(have.name || name))}<div class="grow"><h2>${saved ? 'You already have this file' : 'This is already downloading'}</h2><span class="small clip">${esc(have.name || name)}</span></div><button class="ib" id="shClose" aria-label="Close">${ICON.x}</button></div>
    <button class="btn" id="dupKeep">${saved ? 'Open the saved file' : 'Show downloads'}</button><button class="ghost" id="dupAgain">Download again</button>`, () => answer(false));
  $('#dupKeep').onclick = () => { reply(false); if (saved) S.openFile(have.path); else go('home'); };
  $('#dupAgain').onclick = () => reply(true);
}
/** Adds downloads, asking first about any that are already here. after(n) runs with the number added. */
async function addDownloads(list, after = () => {}) {
  list = [].concat(list);
  const have = await S.duplicates(list), fresh = list.filter((_, n) => !have[n]), dup = list.length - fresh.length;
  if (!dup) { S.add(list); after(list.length); return; }
  if (list.length === 1) { closeSheet(); askDuplicate(list[0].title, have[0], again => { if (again) { S.add(list); after(1); } }); return; }
  const reply = l => { sheetClosed = null; closeSheet(); if (l.length) { S.add(l); after(l.length); } };
  openPanel(`<div class="row"><h2 class="grow">${dup} of ${list.length} are already here</h2><button class="ib" id="shClose" aria-label="Close">${ICON.x}</button></div>
    <div class="mut">They are saved or downloading now.</div>
    <button class="btn" id="dupSkip">${fresh.length ? `Download the other ${fresh.length}` : 'Skip them'}</button><button class="ghost" id="dupAll">Download all ${list.length}</button>`);
  $('#dupSkip').onclick = () => reply(fresh);
  $('#dupAll').onclick = () => reply(list);
}
$('#sheet').addEventListener('click', e => { if (e.target.id === 'sheet') closeSheet(); });
document.addEventListener('keydown', e => { if (e.key === 'Escape') closeSheet(); });

// ---------- BROWSER (tabs, private tabs) ----------
const Tabs = {
  list: [], cur: null, next: 1,
  add(priv, url) {
    const id = this.next++;
    const t = { id, priv, url: null, title: '', blocked: 0, found: [], wv: null, wc: null };
    this.list.push(t); this.cur = id;
    if (url) this.open(t, url); else drawBrowser();
    return t;
  },
  get() { return this.list.find(t => t.id === this.cur); },
  search(q) {
    q = q.trim();
    if (/^https?:\/\//i.test(q)) return q;
    if (/^[^\s]+\.[^\s]+$/.test(q)) return 'https://' + q;
    return 'https://www.google.com/search?q=' + encodeURIComponent(q);
  },
  open(t, input) {
    const url = this.search(input);
    t.url = url; t.found = [];
    if (!t.wv) {
      const wv = document.createElement('webview');
      wv.setAttribute('partition', t.priv ? 'incognito-' + t.id : 'persist:web');
      wv.setAttribute('allowpopups', ''); // lets the main process see new-window links; it still blocks real pop-ups
      wv.setAttribute('src', url);
      wv.addEventListener('dom-ready', () => { t.wc = wv.getWebContentsId(); if (st.prefs.adBlock) wv.insertCSS(window.ADCSS || ''); });
      wv.addEventListener('did-navigate', e => { if (e.url !== t.url) { t.found = []; t.popup = null; t.blocked = 0; } t.url = e.url; if (t.id === Tabs.cur) $('#addr').value = e.url; drawBrowser(); });
      wv.addEventListener('did-navigate-in-page', e => { if (e.isMainFrame) { t.url = e.url; if (t.id === Tabs.cur) $('#addr').value = e.url; } });
      wv.addEventListener('page-title-updated', e => { t.title = e.title; drawTabs(); drawSaveBar(); });
      t.wv = wv;
      $('#views').appendChild(wv);
    } else t.wv.loadURL(url);
    drawBrowser();
  },
  close(id) {
    const i = this.list.findIndex(t => t.id === id); if (i < 0) return;
    const t = this.list[i]; if (t.wv) t.wv.remove();
    this.list.splice(i, 1);
    if (this.cur === id) this.cur = this.list.length ? this.list[Math.max(0, i - 1)].id : null;
    if (!this.list.length) this.add(false); else drawBrowser();
  },
  byWc(wc) { return this.list.find(t => { if (t.wc === wc) return true; try { return t.wv && t.wv.getWebContentsId() === wc; } catch { return false; } }); },
};
function drawTabs() {
  $('#tabStrip').innerHTML = Tabs.list.map(t => `<div class="tab ${t.id === Tabs.cur ? 'on' : ''} ${t.priv ? 'priv' : ''}" data-t="${t.id}">${t.priv ? ICON.hide : ''}<span class="n">${esc(t.title || (t.url ? new URL(t.url).host : t.priv ? 'Private tab' : 'New tab'))}</span><button class="x" data-x="${t.id}" title="Close tab" aria-label="Close tab">${ICON.x}</button></div>`).join('')
    + `<button class="plus" id="newTab" title="New tab" aria-label="New tab">${ICON.plus}</button>`;
  document.querySelectorAll('[data-t]').forEach(el => el.onclick = () => { Tabs.cur = +el.dataset.t; drawBrowser(); });
  document.querySelectorAll('[data-x]').forEach(el => el.onclick = e => { e.stopPropagation(); Tabs.close(+el.dataset.x); });
  $('#newTab').onclick = () => Tabs.add(false);
}
function drawSaveBar() {
  const t = Tabs.get(); if (!t) return;
  $('#saveBar').classList.toggle('hidden', !t.url);
  $('#saveTitle').textContent = t.found.length ? 'Video found on this page' : (t.title || 'This page');
  $('#blockedChip').textContent = `${t.blocked} blocked`;
}
function drawBrowser() {
  if (st.page !== 'browser') return;
  const t = Tabs.get(); if (!t) return;
  drawTabs();
  document.querySelector('.toolbar').classList.toggle('priv', t.priv);
  $('#addr').value = t.url || '';
  Tabs.list.forEach(x => { if (x.wv) x.wv.style.visibility = (x.id === t.id && x.url) ? 'visible' : 'hidden'; });
  let start = $('#startPage');
  if (!t.url) {
    if (!start) { start = document.createElement('div'); start.id = 'startPage'; start.className = 'start'; $('#views').appendChild(start); }
    start.innerHTML = (t.priv ? `<div><h1>Private tab</h1><p class="lead">No history, cookies or cache are kept after you close it. Files you download stay in your folder.</p></div>` : `<h1>What will you discover?</h1>`)
      + `<label class="addr">${ICON.search}<input id="startQ" placeholder="Search Google or paste a link" spellcheck="false"></label>
      <div class="shorts">${[['Google', 'https://www.google.com'], ['Vimeo', 'https://vimeo.com'], ['Archive', 'https://archive.org/details/movies'], ['Pexels', 'https://www.pexels.com/videos/']].map(([n, u]) => `<button class="short g2" data-u="${u}"><i>${n[0]}</i>${n}</button>`).join('')}</div>
      <div class="small">Click any file to download it. Press Save on a page to find its video.</div>`;
    start.classList.remove('hidden');
    const q = $('#startQ'); q.onkeydown = e => { if (e.key === 'Enter' && q.value.trim()) Tabs.open(t, q.value); }; setTimeout(() => q.focus(), 30);
    start.querySelectorAll('[data-u]').forEach(el => el.onclick = () => Tabs.open(t, el.dataset.u));
  } else if (start) start.classList.add('hidden');
  drawSaveBar();
  drawVpnChip();
}
function drawVpnChip() { const c = $('#vpnChip'); c.textContent = st.vpn.state === 'on' ? 'VPN on' : st.vpn.state === 'connecting' ? 'VPN…' : 'VPN off'; c.style.color = st.vpn.state === 'on' ? 'var(--sage)' : ''; }
$('#addr').addEventListener('keydown', e => { if (e.key === 'Enter') { const t = Tabs.get(); if (t && e.target.value.trim()) Tabs.open(t, e.target.value); } });
$('#bBack').onclick = () => { const t = Tabs.get(); if (t && t.wv && t.wv.canGoBack()) t.wv.goBack(); else if (t) { t.url = null; drawBrowser(); } };
$('#bFwd').onclick = () => { const t = Tabs.get(); t && t.wv && t.wv.canGoForward() && t.wv.goForward(); };
$('#bReload').onclick = () => { const t = Tabs.get(); t && t.wv && t.url && t.wv.reload(); };
$('#bPrivate').onclick = () => Tabs.add(true);
$('#vpnChip').onclick = () => go('vpn');
$('#saveBtn').onclick = () => { const t = Tabs.get(); if (t && t.url) { let wc = t.wc; try { wc = t.wv.getWebContentsId(); } catch {} openSheet(t.url, t.found.slice(), wc); } };
S.on('web-blocked', d => { const t = Tabs.byWc(d.wc); if (t) { t.blocked++; if (d.popup) t.popup = d.popup; if (t.id === Tabs.cur) drawSaveBar(); } });
S.on('web-media', d => { const t = Tabs.byWc(d.wc); if (t && !t.found.includes(d.url)) { t.found.push(d.url); if (t.found.length > 20) t.found.shift(); if (t.id === Tabs.cur) drawSaveBar(); } });
S.on('web-download', d => {
  toast(`Downloading ${d.name}`);
  // The link opened a new tab only to deliver a file: close the empty tab again.
  const t = d.blank && d.wc != null && Tabs.byWc(d.wc);
  if (t && Tabs.list.length > 1) Tabs.close(t.id);
});
S.on('web-open-tab', d => { const t = Tabs.byWc(d.wc); Tabs.add(t ? t.priv : false, d.url); });
S.on('web-duplicate', d => {
  const t = d.blank && d.wc != null && Tabs.byWc(d.wc);
  if (t && Tabs.list.length > 1) Tabs.close(t.id);
  askDuplicate(d.name, d.have, again => S.duplicateAnswer(d.ask, again));
});
$('#blockedChip').onclick = () => {
  const t = Tabs.get(); if (!t) return;
  openPanel(`<div class="row"><h2 class="grow">${t.blocked} blocked on this page</h2><button class="ib" id="shClose" aria-label="Close">${ICON.x}</button></div>
    <div class="mut">${t.popup ? `The last pop-up went to <b>${esc(new URL(t.popup).host || t.popup)}</b>. Open it only if you trust it.` : 'Ads and trackers only. No pop-ups.'}</div>
    ${t.popup ? '<button class="ghost" id="popOpen">Open it in this tab</button>' : ''}`);
  if (t.popup) $('#popOpen').onclick = () => { const u = t.popup; closeSheet(); Tabs.open(t, u); };
};
document.addEventListener('keydown', e => {
  if (!(S.platform === 'darwin' ? e.metaKey : e.ctrlKey)) return;
  if (e.key === 't' && !e.shiftKey) { go('browser'); Tabs.add(false); e.preventDefault(); }
  if ((e.key === 'n' || e.key === 'N') && e.shiftKey) { go('browser'); Tabs.add(true); e.preventDefault(); }
  if (e.key === 'w' && st.page === 'browser' && Tabs.cur) { Tabs.close(Tabs.cur); e.preventDefault(); }
  if (e.key === 'l' && st.page === 'browser') { $('#addr').select(); e.preventDefault(); }
});

// ---------- LIBRARY ----------
function renderLibrary() {
  const saved = st.items.filter(i => i.status === 'done').sort((a, b) => b.finishedAt - a.finishedAt);
  const kinds = [['all', 'All'], ['video', 'Videos'], ['music', 'Music'], ['document', 'Documents'], ['app', 'Apps'], ['archive', 'Archives'], ['image', 'Images'], ['torrent', 'Torrents'], ['file', 'Other']];
  const kindOfItem = i => i.torrent && !/\.[a-z0-9]{2,5}$/i.test(i.fileName || '') ? 'torrent' : kindOf(i.fileName, i);
  const shown = saved.filter(i => (st.libFilter === 'all' || kindOfItem(i) === st.libFilter) && (!st.libQ || (i.fileName || i.title).toLowerCase().includes(st.libQ.toLowerCase()) || i.url.toLowerCase().includes(st.libQ.toLowerCase())));
  $('#page-library').innerHTML = `<div class="wrap">
    <div class="row end"><h1 class="grow">Everything you saved</h1><label class="input search">${ICON.search}<input id="libQ" placeholder="Search by name or site" value="${esc(st.libQ)}"></label></div>
    <div class="row"><div class="chips grow">${kinds.map(([k, l]) => { const n = k === 'all' ? saved.length : saved.filter(i => kindOfItem(i) === k).length; return k === 'all' || n ? `<button class="chip ${st.libFilter === k ? 'sel' : ''}" data-k="${k}">${l} ${n}</button>` : ''; }).join('')}</div><button class="ghost" id="openFolder">${ICON.folder}Open folder</button></div>
    ${shown.length ? `<div class="grid">${shown.map(i => { const k = kindOfItem(i), b = (a, l, ic) => `<button class="ib" data-act="${a}" data-id="${i.id}" title="${l}" aria-label="${l}">${ICON[ic]}</button>`; return `<div class="tile g2" data-open="${i.id}"><div class="t k-${k}">${ICON[k]}</div><div class="b"><b class="clip" title="${esc(i.fileName || i.title)}">${esc(i.fileName || i.title)}</b>
      <span class="small num">${[fmtSize(i.total), new Date(i.finishedAt).toLocaleDateString(undefined, { day: 'numeric', month: 'short' })].join(' · ')}</span>
      <div class="acts">${b('open', 'Open', 'play')}${b('reveal', 'Show in folder', 'folder')}${b('copy', 'Copy link', 'link')}${b('del', 'Move to Trash', 'trash')}</div></div></div>`; }).join('')}</div>`
      : `<div class="g2 empty">${saved.length ? 'No files match.' : 'Nothing saved yet. Paste a link on Home, or click a file in the Browser.'}</div>`}
  </div>`;
  const q = $('#libQ'); q.oninput = () => { st.libQ = q.value; const pos = q.selectionStart; renderLibrary(); const n = $('#libQ'); n.focus(); n.setSelectionRange(pos, pos); };
  document.querySelectorAll('[data-k]').forEach(b => b.onclick = () => { st.libFilter = b.dataset.k; renderLibrary(); });
  $('#openFolder').onclick = () => S.openFolder();
  bindItemActions($('#page-library'));
}

// ---------- VPN ----------
function renderVpn() {
  const v = st.vpn, on = v.state === 'on', wait = v.state === 'connecting';
  const secs = v.since ? Math.floor((Date.now() - v.since) / 1000) : 0;
  const clock = `${String(Math.floor(secs / 3600)).padStart(2, '0')}:${String(Math.floor(secs % 3600 / 60)).padStart(2, '0')}:${String(secs % 60).padStart(2, '0')}`;
  const state = on ? 'Protected' : wait ? `Connecting… ${v.progress}%` : v.state === 'error' ? "Couldn't connect" : 'Not connected';
  $('#page-vpn').innerHTML = `<div class="wrap">
    <div><h1>Browse privately, anywhere</h1><p class="lead">Protect public Wi-Fi and reach sites your network blocks.</p></div>
    <div class="cols">
      <div class="g3 vpn">
        <button class="orb ${on ? 'on' : wait ? 'wait' : ''}" id="orb" aria-label="${on ? 'Disconnect' : 'Connect'}">${ICON.power}</button>
        <div><h1>${state}</h1><div class="mut num" style="margin-top:8px">${esc(on ? `Connected ${clock} · ${v.message}` : wait ? (v.message || 'Building a private route…') + ' The first connection can take a minute.' : v.state === 'error' ? v.message : 'Press the button to connect')}</div></div>
        ${wait ? `<div class="bar" style="width:240px"><i style="width:${v.progress}%"></i></div>` : ''}
        <span class="small">Free, powered by the Tor network</span>
      </div>
      <div class="g2 pad stack">
        <h2>What it covers</h2>
        <ul class="ticks">${['Hides your browsing from your Wi-Fi or network', 'Opens sites your school, office or network blocks', 'Covers the SaSri browser and all downloads, except torrents', 'No sign-up and no data limit'].map(t => `<li>${ICON.check}<span>${t}</span></li>`).join('')}</ul>
        <div class="setrow"><span class="grow">Connect when SaSri opens</span>${sw(st.prefs.vpnAuto, 'Connect when SaSri opens', 'id="vpnAuto"')}</div>
        <div class="small">Pages can load more slowly while it's on. Some sites block VPN connections. Use it only for legal content.</div>
      </div>
    </div></div>`;
  $('#orb').onclick = () => S.vpnToggle();
  $('#vpnAuto').onclick = async () => { st.prefs = await S.setPrefs({ vpnAuto: !st.prefs.vpnAuto }); renderVpn(); };
}
setInterval(() => { if (st.page === 'vpn' && st.vpn.state === 'on') renderVpn(); }, 1000);

// ---------- SETTINGS ----------
function renderSettings() {
  const p = st.prefs;
  const tog = (k, label, sub) => `<div class="setrow"><span class="grow">${label}${sub ? `<div class="small">${sub}</div>` : ''}</span>${sw(p[k], label, `data-sw="${k}"`)}</div>`;
  const step = (k, label, min, max, fmt) => `<div class="setrow"><span class="grow">${label}</span><div class="step"><button data-st="${k}" data-d="-1" data-min="${min}" data-max="${max}" aria-label="Less">−</button><b>${fmt ? fmt(p[k]) : p[k]}</b><button data-st="${k}" data-d="1" data-min="${min}" data-max="${max}" aria-label="More">+</button></div></div>`;
  const pills = (k, opts) => `<div class="chips">${opts.map(([v, l]) => `<button class="chip ${p[k] === v ? 'sel' : ''}" data-pk="${k}" data-pv='${JSON.stringify(v)}'>${l}</button>`).join('')}</div>`;
  $('#page-settings').innerHTML = `<div class="wrap"><h1>Make it work your way</h1>
    <div class="settings">
      <div class="g2 pad"><h2>Speed</h2>${step('maxFiles', 'Files at the same time', 1, 10)}${step('connections', 'Connections per file', 1, 32)}${step('speedLimitMB', 'Speed limit', 0, 100, v => v ? v + ' MB/s' : 'Off')}${tog('autoPaste', 'Auto-paste copied links')}</div>
      <div class="g2 pad stack"><h2>Quality</h2><div class="mut">Usual video quality</div>${pills('quality', [[0, 'Best'], [2160, '4K'], [1080, '1080p'], [720, '720p'], [480, '480p']])}<div class="mut">Subtitle language</div>${pills('subsLang', [['en', 'English'], ['ta', 'தமிழ்'], ['hi', 'हिन्दी']])}</div>
      <div class="g2 pad"><h2>Browser and privacy</h2>${tog('adBlock', 'Block ads and trackers')}${tog('popupBlock', 'Block pop-ups', 'Pages can’t open new tabs or windows. Links you click open in the same tab.')}${tog('vpnAuto', 'Connect VPN when SaSri opens')}</div>
      <div class="g2 pad stack"><h2>Saving</h2><div class="mut" style="word-break:break-all">${esc(p.folder)}</div><div class="row"><button class="ghost" id="chooseFolder">Choose folder…</button><button class="ghost" id="openFolder2">Open</button></div><div class="small">SaSri Flow Downloader ${esc(st.version || '')}. Download only what you own or have permission to save.</div></div>
    </div></div>`;
  const pg = $('#page-settings');
  pg.querySelectorAll('[data-sw]').forEach(b => b.onclick = async () => { st.prefs = await S.setPrefs({ [b.dataset.sw]: !p[b.dataset.sw] }); renderSettings(); });
  pg.querySelectorAll('[data-st]').forEach(b => b.onclick = async () => { const k = b.dataset.st, v = Math.min(+b.dataset.max, Math.max(+b.dataset.min, p[k] + +b.dataset.d)); st.prefs = await S.setPrefs({ [k]: v }); renderSettings(); });
  pg.querySelectorAll('[data-pk]').forEach(b => b.onclick = async () => { st.prefs = await S.setPrefs({ [b.dataset.pk]: JSON.parse(b.dataset.pv) }); renderSettings(); });
  $('#chooseFolder').onclick = async () => { st.prefs = await S.chooseFolder(); renderSettings(); };
  $('#openFolder2').onclick = () => S.openFolder();
}

// ---------- shared ----------
function render() {
  const p = st.page;
  if (p === 'home') { const f = document.activeElement && document.activeElement.id; renderHome(); if (f && $('#' + f)) { const el = $('#' + f); el.focus(); if (el.setSelectionRange) el.setSelectionRange(el.value.length, el.value.length); } }
  else if (p === 'library') renderLibrary();
  else if (p === 'vpn') renderVpn();
  else if (p === 'settings') renderSettings();
  else if (p === 'browser') drawBrowser();
  const run = st.items.filter(i => i.status === 'running'), mb = run.reduce((s, i) => s + (i.speed || 0), 0) / 1048576;
  document.documentElement.style.setProperty('--lit', run.length ? Math.min(1, .7 + mb / 40).toFixed(2) : .5); // the S brightens as files come in
  document.body.toggleAttribute('data-busy', run.length > 0);
  const b = $('#vpnBadge'); b.textContent = st.vpn.state === 'on' ? 'ON' : st.vpn.state === 'connecting' ? '…' : 'OFF'; b.className = 'badge ' + (st.vpn.state === 'on' ? 'on' : st.vpn.state === 'connecting' ? 'wait' : 'off');
  $('#libDot').style.display = st.items.some(i => i.status === 'running') ? 'block' : 'none';
  $('#disk').innerHTML = `<b>${fmtSize(st.disk.free)}</b> <span class="mut">free of</span> <b>${fmtSize(st.disk.total)}</b>`;
  $('#diskBar').style.width = st.disk.total ? Math.round((1 - st.disk.free / st.disk.total) * 100) + '%' : '0';
}
let pending = false;
function soon() { if (pending) return; pending = true; requestAnimationFrame(() => { pending = false; const typing = document.activeElement && /INPUT|TEXTAREA/.test(document.activeElement.tagName) && st.page === 'home'; if (typing) { refreshHomeLists(); } else render(); }); }
function refreshHomeLists() { // update progress without disturbing the text box being typed in
  const scroll = $('#page-home').scrollTop; const f = document.activeElement; const id = f && f.id, pos = f && f.selectionStart;
  renderHome(); $('#page-home').scrollTop = scroll; if (id && $('#' + id)) { const el = $('#' + id); el.focus(); try { el.setSelectionRange(pos, pos); } catch {} }
}
S.on('items', items => { st.items = items; soon(); });
S.on('vpn', v => { st.vpn = v; soon(); drawVpnChip(); });
S.on('focus', async () => {
  if (!st.prefs.autoPaste) return;
  const t = (await S.clipboard()) || ''; const m = /(https?:\/\/\S+|magnet:\?\S+)/.exec(t);
  if (m && m[1] !== localStorage.getItem('lastClip')) { localStorage.setItem('lastClip', m[1]); if (!st.link) { st.link = m[1]; st.mode = 'link'; if (st.page === 'home') renderHome(); } }
});
(async () => {
  [st.items, st.prefs, st.vpn, st.tools, st.disk, st.version] = await Promise.all([S.items(), S.prefs(), S.vpn(), S.tools(), S.disk(), S.version()]);
  window.ADCSS = S.css || '';
  $('#ver').textContent = `Version ${st.version}`;
  go('home');
  setTimeout(() => { $('#splash').style.opacity = 0; setTimeout(() => $('#splash').remove(), 400); }, 1300);
  setInterval(async () => { st.tools = await S.tools(); st.disk = await S.disk(); }, 5000);
})();
