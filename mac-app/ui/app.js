'use strict';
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
function toast(t) { const el = $('#toast'); el.textContent = t; el.classList.remove('hidden'); clearTimeout(toast.t); toast.t = setTimeout(() => el.classList.add('hidden'), 2600); }

const st = { page: 'home', items: [], prefs: {}, mode: 'link', link: '', magnet: '', many: '', libFilter: 'all', libQ: '', vpn: { state: 'off', progress: 0, message: '' }, tools: {}, disk: { free: 0, total: 0 } };

// ---------- navigation ----------
function go(p) {
  st.page = p;
  document.querySelectorAll('.page').forEach(x => x.classList.toggle('show', x.id === 'page-' + p));
  document.querySelectorAll('.nav').forEach(x => x.classList.toggle('on', x.dataset.go === p));
  if (p === 'browser' && !Tabs.list.length) Tabs.add(false);
  render();
}
document.querySelectorAll('[data-go]').forEach(el => el.addEventListener('click', () => { go(el.dataset.go); if (el.id === 'addBtn') setTimeout(() => { const i = $('#linkIn'); i && i.focus(); }, 50); }));

// ---------- HOME ----------
function addMagnet(m) {
  m = m.trim(); if (!m.startsWith('magnet:?')) return false;
  const dn = /[?&]dn=([^&]+)/.exec(m);
  S.add({ url: m, title: dn ? decodeURIComponent(dn[1].replace(/\+/g, ' ')) : 'Torrent', torrent: true, label: 'Torrent' });
  return true;
}
function startLink() {
  let u = (st.link || '').trim(); if (!u) return;
  if (u.startsWith('magnet:')) { addMagnet(u); st.link = ''; toast('Torrent added to downloads'); renderHome(); return; }
  if (!/^https?:/i.test(u)) u = 'https://' + u;
  openSheet(u);
}
function renderHome() {
  const it = st.items, active = it.filter(i => i.status !== 'done'), saved = it.filter(i => i.status === 'done').sort((a, b) => b.finishedAt - a.finishedAt);
  const month = Date.now() - 30 * 864e5;
  const p = st.prefs;
  const modeBody = st.mode === 'link' ? `
      <div class="row"><div class="input grow">${ICON.link}<input id="linkIn" placeholder="Paste a video, file or playlist link" value="${esc(st.link)}" spellcheck="false"><button class="mini" id="pasteBtn">Paste</button></div>
      <button class="btn" id="goBtn" style="height:52px" ${st.link.trim() ? '' : 'disabled'}>${ICON.dl}Download</button></div>
      <div class="small">Works for any file (PDF, ZIP, DMG, music, images…) and for video pages and playlists.</div>`
    : st.mode === 'torrent' ? `
      <div class="row"><div class="input grow">${ICON.link}<input id="magIn" placeholder="Paste a magnet link" value="${esc(st.magnet)}" spellcheck="false"><button class="mini" id="pasteMag">Paste</button></div>
      <button class="btn" id="magBtn" style="height:52px" ${st.magnet.trim().startsWith('magnet:') ? '' : 'disabled'}>${ICON.dl}Download</button>
      <button class="ghost" id="torFile" style="height:52px">Open .torrent file</button></div>
      <div class="small">Torrents save to your download folder. They don't go through the VPN. Download only legal content.</div>`
    : `<textarea id="manyIn" placeholder="Paste several links, one per line" spellcheck="false">${esc(st.many)}</textarea>
      <div class="row"><button class="btn" id="manyBtn">${ICON.dl}<span id="manyLabel">Download</span></button><span class="small">Files download directly; video pages use your usual quality.</span></div>`;
  $('#page-home').innerHTML = `<div class="wrap">
    <div class="row" style="align-items:flex-start">
      <div class="grow"><div class="eb">WORKSPACE</div><h1>Your files. One click away.</h1><div class="mut" style="font-size:16px">Download links, files, videos and torrents in one place.</div></div>
      <button class="chip" data-go2="vpn"><span class="dot" style="background:${st.vpn.state === 'on' ? 'var(--green)' : st.vpn.state === 'connecting' ? 'var(--violet)' : 'var(--muted)'}"></span>${st.vpn.state === 'on' ? 'VPN on' : st.vpn.state === 'connecting' ? 'VPN connecting…' : 'VPN off'}</button>
    </div>
    <div class="card" style="display:flex;flex-direction:column;gap:16px;padding:24px 26px">
      <h2>New download</h2>
      <div class="seg"><button data-mode="link" class="${st.mode === 'link' ? 'on' : ''}">Link or file</button><button data-mode="torrent" class="${st.mode === 'torrent' ? 'on' : ''}">Torrent</button><button data-mode="many" class="${st.mode === 'many' ? 'on' : ''}">Many links</button></div>
      ${modeBody}
      <div class="chips">
        <button class="chip" data-go2="settings"><span class="mut">Quality</span> ${p.quality ? p.quality + 'p' : 'Best'}</button>
        <button class="chip" id="folderChip"><span class="mut">Save to</span> ${esc(String(p.folder || '').split('/').pop())}</button>
        <button class="chip" data-go2="settings">${p.maxFiles} at a time</button>
        <button class="chip" data-go2="settings">${p.speedLimitMB ? 'Limit ' + p.speedLimitMB + ' MB/s' : 'No speed limit'}</button>
        ${st.tools.state === 'installing' ? `<span class="small">${esc(st.tools.message)}</span>` : st.tools.state === 'error' ? `<span class="small err">${esc(st.tools.message)}</span>` : p.autoPaste ? '<span class="small">Auto-paste is on</span>' : ''}
      </div>
    </div>
    <div class="stats">
      <div class="card stat"><svg viewBox="0 0 24 24" style="color:var(--cyan)"><path d="M12 4v11M7 10l5 5 5-5M5 20h14"/></svg><div><b>${it.filter(i => i.status === 'running').length}</b><span class="mut">Active downloads</span></div></div>
      <div class="card stat"><svg viewBox="0 0 24 24" style="color:var(--ct)"><circle cx="12" cy="12" r="9"/><path d="M8 12l3 3 5-6"/></svg><div><b>${saved.length}</b><span class="mut">Saved files</span></div></div>
      <div class="card stat"><svg viewBox="0 0 24 24" style="color:var(--violet)"><path d="M3 17l6-6 4 4 8-8M15 7h6v6"/></svg><div><b>${fmtSize(saved.filter(i => i.finishedAt > month).reduce((s, i) => s + (i.total || 0), 0))}</b><span class="mut">Downloaded this month</span></div></div>
      <div class="card stat"><svg viewBox="0 0 24 24" style="color:var(--pink)"><rect x="3" y="12" width="18" height="8" rx="2"/><path d="M5 12l2-7h10l2 7M7 16h2"/></svg><div><b>${fmtSize(st.disk.free)}</b><span class="mut">Available space</span></div></div>
    </div>
    ${active.length ? `<div class="card" style="display:flex;flex-direction:column;gap:16px"><div class="row"><h2 class="grow" style="font-size:18px">In progress</h2><span class="small">Total ${fmtSpeed(active.reduce((s, i) => s + (i.speed || 0), 0)) || '—'}</span></div>${active.map(activeRow).join('')}</div>` : ''}
    ${saved.length ? `<div style="display:flex;flex-direction:column;gap:12px"><div class="row"><h2 class="grow">Recently saved</h2><a class="nav" style="height:auto;padding:0;color:var(--ct);font-weight:600" data-go2="library">View library →</a></div>${saved.slice(0, 3).map(savedRow).join('')}</div>` : ''}
    ${!it.length ? `<div class="card tip"><b>Tip</b><div class="mut">Copy a link anywhere and come back: SaSri pastes it for you. Or open the Browser to find videos on any page.</div></div>` : ''}
    <div class="small">Download only what you own or have permission to save. Private and copy-protected videos are not supported.</div>
  </div>`;
  bindHome();
}
function activeRow(i) {
  const line = i.status === 'running' ? [i.label, fmtSpeed(i.speed), i.error || fmtEta(i.eta), (i.parts || []).length > 1 ? i.parts.length + ' parts' : ''].filter(Boolean).join(' · ')
    : i.status === 'paused' ? 'Paused' : i.status === 'queued' ? 'Waiting to start' : i.status === 'waiting' ? (i.error || 'Waiting') : (i.error || 'Failed');
  const btn = ['running', 'queued', 'waiting'].includes(i.status) ? `<button class="ib" data-act="pause" data-id="${i.id}" title="Pause">${ICON.pause}</button>`
    : i.status === 'failed' ? `<button class="ib" data-act="resume" data-id="${i.id}" title="Try again">${ICON.retry}</button>` : `<button class="ib" data-act="resume" data-id="${i.id}" title="Resume">${ICON.play}</button>`;
  return `<div class="item"><div class="thumb k-${kindOf(i.fileName || i.title, i)}"></div><div class="grow" style="display:flex;flex-direction:column;gap:6px">
    <div class="row"><b class="grow" style="white-space:nowrap;overflow:hidden;text-overflow:ellipsis">${esc(i.title)}</b><span class="small">${i.total > 0 ? fmtSize(i.done) + ' of ' + fmtSize(i.total) : Math.round(i.progress * 100) + '%'}</span></div>
    <div class="bar"><i style="width:${Math.round(i.progress * 100)}%"></i></div><span class="small ${i.status === 'failed' ? 'err' : ''}">${esc(line)}</span></div>
    ${btn}<button class="ib" data-act="cancel" data-id="${i.id}" title="Cancel">${ICON.x}</button></div>`;
}
function savedRow(i) {
  const ext = String(i.fileName || '').includes('.') ? i.fileName.split('.').pop().toUpperCase() : '';
  return `<div class="card item" style="padding:12px" data-open="${i.id}"><div class="thumb k-${kindOf(i.fileName, i)}" style="width:120px;height:68px"></div>
    <div class="grow"><b style="display:block;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;font-size:15px">${esc(i.fileName || i.title)}</b><span class="small">${[ext, fmtSize(i.total), i.label].filter(Boolean).join(' · ')}</span></div>
    <span class="ok">✓ Completed</span><button class="ib" data-act="reveal" data-id="${i.id}" title="Show in Finder">${ICON.folder}</button></div>`;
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
    $('#magBtn').onclick = () => { if (addMagnet(st.magnet)) { st.magnet = ''; toast('Torrent added to downloads'); renderHome(); } };
    $('#torFile').onclick = async () => { const r = await S.chooseTorrent(); if (r) { S.add({ url: r.path, title: r.name, torrent: true, label: 'Torrent' }); toast('Torrent added to downloads'); } };
  }
  const ma = $('#manyIn');
  if (ma) {
    const links = () => [...new Set((st.many.match(/(https?:\/\/\S+|magnet:\?\S+)/g) || []))];
    const upd = () => { const n = links().length; $('#manyLabel').textContent = n ? `Download ${n} link${n === 1 ? '' : 's'}` : 'Download'; $('#manyBtn').disabled = !n; };
    ma.oninput = () => { st.many = ma.value; upd(); }; upd();
    $('#manyBtn').onclick = () => {
      const l = links(); const files = [];
      l.forEach(u => { if (u.startsWith('magnet:')) addMagnet(u); else files.push({ url: u, title: u, auto: true }); });
      if (files.length) S.add(files);
      st.many = ''; toast(`${l.length} added to downloads`); renderHome();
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
async function openSheet(url, sniffed = []) {
  const panel = $('#sheetPanel');
  $('#sheet').classList.remove('hidden');
  panel.innerHTML = `<div class="row" style="justify-content:center;min-height:120px;gap:14px"><span class="mut">Looking at the link…</span></div>`;
  const p = await S.probe(url);
  const head = (t, s) => `<div class="row"><div style="width:40px;height:40px;border-radius:11px;background:var(--cyan);color:var(--on);display:grid;place-items:center">${ICON.dl}</div>
    <div class="grow"><h2 style="font-size:18px">${esc(t)}</h2>${s ? `<span class="small">${esc(s)}</span>` : ''}</div><button class="ib" id="shClose">${ICON.x}</button></div>`;
  const done = n => { st.link = ''; closeSheet(); toast(n === 1 ? 'Added to downloads' : `${n} downloads added`); if (st.page !== 'browser') go('home'); };
  const note = `<div class="small" style="text-align:center">Save only what you own or have permission to keep.</div>`;
  if (p.kind === 'direct') {
    const h = p.head;
    panel.innerHTML = head('File found', h.mime) + `<div class="card" style="padding:16px"><b>${esc(h.fileName)}</b><div class="small">${h.size > 0 ? fmtSize(h.size) : 'Size unknown'}</div>${h.ranges ? `<div class="small" style="color:var(--mint)">Fast download: split into up to ${st.prefs.connections} parts</div>` : ''}</div>
      <button class="btn" id="shGo">${ICON.dl}Download${h.size > 0 ? ' · ' + fmtSize(h.size) : ''}</button>` + note;
    $('#shGo').onclick = () => { S.add({ url: p.url, title: h.fileName, fileName: h.fileName, total: h.size, label: fmtSize(h.size) }); done(1); };
  } else if (p.kind === 'video') {
    const vids = p.options.filter(o => !o.audioOnly), pref = st.prefs.quality;
    let pick = (pref > 0 ? vids.find(o => o.height > 0 && o.height <= pref) : vids[0]) || vids[vids.length - 1] || p.options[0];
    let subs = false, trim = false;
    const draw = () => {
      panel.innerHTML = head(p.title, [p.site, p.duration ? Math.floor(p.duration / 60) + ':' + String(Math.round(p.duration % 60)).padStart(2, '0') : ''].filter(Boolean).join(' · '))
        + p.options.map((o, n) => `<div class="opt ${o === pick ? 'on' : ''}" data-o="${n}"><span class="r"></span><b>${esc(o.label)}</b><span class="small">${o.size > 0 ? '≈ ' + fmtSize(o.size) : ''}</span></div>`).join('')
        + (p.hasSubs && !pick.audioOnly ? `<div class="setrow"><span class="grow">Subtitles <span class="small">(${esc(st.prefs.subsLang)})</span></span><button class="sw ${subs ? 'on' : ''}" id="swSubs"></button></div>` : '')
        + `<div class="setrow"><span class="grow">Trim a clip <span class="small">save only part of the video</span></span><button class="sw ${trim ? 'on' : ''}" id="swTrim"></button></div>`
        + (trim ? `<div class="row"><span class="mut">From</span><div class="input" style="height:40px;width:110px"><input id="tFrom" value="0:00"></div><span class="mut">To</span><div class="input" style="height:40px;width:110px"><input id="tTo" value="0:30"></div></div>` : '')
        + `<button class="btn" id="shGo">${ICON.dl}Download${pick.size > 0 && !trim ? ' · ≈ ' + fmtSize(pick.size) : ''}</button>` + note;
      panel.querySelectorAll('[data-o]').forEach(el => el.onclick = () => { pick = p.options[+el.dataset.o]; draw(); });
      const ss = $('#swSubs'); if (ss) ss.onclick = () => { subs = !subs; draw(); };
      $('#swTrim').onclick = () => { trim = !trim; draw(); };
      $('#shClose').onclick = closeSheet;
      $('#shGo').onclick = () => {
        S.add({ url: p.url, title: p.title, site: true, format: pick.format, audioOnly: pick.audioOnly, subs, trimFrom: trim ? $('#tFrom').value : null, trimTo: trim ? $('#tTo').value : null, label: pick.audioOnly ? 'MP3' : pick.label, total: pick.size });
        done(1);
      };
    };
    draw(); return;
  } else if (p.kind === 'playlist') {
    const picked = new Set(p.entries.map(e => e.url)); let q = st.prefs.quality || 1080;
    const draw = () => {
      panel.innerHTML = head(p.title, `${p.entries.length} videos`)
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
        S.add(list); done(list.length);
      };
    };
    draw(); return;
  } else {
    panel.innerHTML = head('Nothing to save here', null) + `<div class="mut">${esc(p.message)}</div>`
      + (sniffed.length ? `<b>Media files seen on this page</b>` + sniffed.map((f, n) => `<div class="row"><span class="grow mut" style="white-space:nowrap;overflow:hidden;text-overflow:ellipsis">${esc(f.split('?')[0].split('/').pop())}</span><button class="ghost" data-s="${n}">Save</button></div>`).join('') : '')
      + `<button class="ghost" id="shOk" style="align-self:flex-start">Close</button>`;
    panel.querySelectorAll('[data-s]').forEach(b => b.onclick = () => { const f = sniffed[+b.dataset.s]; S.add({ url: f, title: f.split('?')[0].split('/').pop() }); done(1); });
    $('#shOk').onclick = closeSheet;
  }
  const c = $('#shClose'); if (c) c.onclick = closeSheet;
}
function closeSheet() { $('#sheet').classList.add('hidden'); }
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
      wv.setAttribute('src', url);
      wv.addEventListener('dom-ready', () => { t.wc = wv.getWebContentsId(); if (st.prefs.adBlock) wv.insertCSS(window.ADCSS || ''); });
      wv.addEventListener('did-navigate', e => { if (e.url !== t.url) t.found = []; t.url = e.url; if (t.id === Tabs.cur) $('#addr').value = e.url; drawBrowser(); });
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
  byWc(wc) { return this.list.find(t => t.wc === wc); },
};
function drawTabs() {
  $('#tabStrip').innerHTML = Tabs.list.map(t => `<div class="tab ${t.id === Tabs.cur ? 'on' : ''} ${t.priv ? 'priv' : ''}" data-t="${t.id}">${t.priv ? '<svg viewBox="0 0 24 24" style="width:14px;height:14px"><path d="M3 3l18 18M10.6 6.1A10 10 0 0 1 12 6c5 0 9 6 9 6a17 17 0 0 1-3 3.6M6.6 6.6A17 17 0 0 0 3 12s4 6 9 6a9 9 0 0 0 4.4-1.1"/></svg>' : ''}<span class="n">${esc(t.title || (t.url ? new URL(t.url).host : t.priv ? 'Private tab' : 'New tab'))}</span><button class="x" data-x="${t.id}" title="Close tab">✕</button></div>`).join('')
    + `<button class="plus" id="newTab" title="New tab">+</button>`;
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
    start.innerHTML = (t.priv ? `<div style="color:var(--violet)"><svg viewBox="0 0 24 24" style="width:46px;height:46px"><path d="M3 3l18 18M10.6 6.1A10 10 0 0 1 12 6c5 0 9 6 9 6a17 17 0 0 1-3 3.6M6.6 6.6A17 17 0 0 0 3 12s4 6 9 6a9 9 0 0 0 4.4-1.1"/></svg></div><h1>Private tab</h1><div class="mut" style="max-width:560px">Nothing from this tab is kept: no history, cookies or cache after you close it. Turn on the VPN to hide your browsing from your network too.</div>` : `<h1>What will you discover?</h1>`)
      + `<label class="addr big"><svg viewBox="0 0 24 24"><circle cx="11" cy="11" r="7"/><path d="M20 20l-4-4"/></svg><input id="startQ" placeholder="Search Google or paste a link" spellcheck="false"></label>
      <div class="shorts">${[['Google', 'https://www.google.com'], ['Vimeo', 'https://vimeo.com'], ['Archive', 'https://archive.org/details/movies'], ['Pexels', 'https://www.pexels.com/videos/']].map(([n, u]) => `<div class="short" data-u="${u}"><i>${n[0]}</i>${n}</div>`).join('')}</div>
      <div class="small">Ads and pop-ups are blocked. Click Save on any page to find its video.</div>`;
    start.classList.remove('hidden');
    const q = $('#startQ'); q.onkeydown = e => { if (e.key === 'Enter' && q.value.trim()) Tabs.open(t, q.value); }; setTimeout(() => q.focus(), 30);
    start.querySelectorAll('[data-u]').forEach(el => el.onclick = () => Tabs.open(t, el.dataset.u));
  } else if (start) start.classList.add('hidden');
  drawSaveBar();
  drawVpnChip();
}
function drawVpnChip() { const c = $('#vpnChip'); c.textContent = st.vpn.state === 'on' ? 'VPN on' : st.vpn.state === 'connecting' ? 'VPN…' : 'VPN off'; c.style.color = st.vpn.state === 'on' ? 'var(--mint)' : ''; }
$('#addr').addEventListener('keydown', e => { if (e.key === 'Enter') { const t = Tabs.get(); if (t && e.target.value.trim()) Tabs.open(t, e.target.value); } });
$('#bBack').onclick = () => { const t = Tabs.get(); if (t && t.wv && t.wv.canGoBack()) t.wv.goBack(); else if (t) { t.url = null; drawBrowser(); } };
$('#bFwd').onclick = () => { const t = Tabs.get(); t && t.wv && t.wv.canGoForward() && t.wv.goForward(); };
$('#bReload').onclick = () => { const t = Tabs.get(); t && t.wv && t.url && t.wv.reload(); };
$('#bPrivate').onclick = () => Tabs.add(true);
$('#vpnChip').onclick = () => go('vpn');
$('#saveBtn').onclick = () => { const t = Tabs.get(); if (t && t.url) openSheet(t.url, t.found.slice()); };
let pendingPopup = null;
$('#popupOpen').onclick = () => { if (pendingPopup) Tabs.add(pendingPopup.priv, pendingPopup.url); pendingPopup = null; $('#popupBar').classList.add('hidden'); };
$('#popupClose').onclick = () => { pendingPopup = null; $('#popupBar').classList.add('hidden'); };
S.on('web-blocked', d => { const t = Tabs.byWc(d.wc); if (t) { t.blocked++; if (t.id === Tabs.cur) drawSaveBar(); } });
S.on('web-media', d => { const t = Tabs.byWc(d.wc); if (t && !t.found.includes(d.url)) { t.found.push(d.url); if (t.found.length > 20) t.found.shift(); if (t.id === Tabs.cur) drawSaveBar(); } });
S.on('web-open-tab', d => { const t = Tabs.byWc(d.wc); Tabs.add(t ? t.priv : false, d.url); });
S.on('web-popup', d => { const t = Tabs.byWc(d.wc); if (t) t.blocked++; pendingPopup = { url: d.url, priv: t ? t.priv : false }; let h = d.url; try { h = new URL(d.url).host; } catch {} $('#popupText').textContent = 'Pop-up blocked: ' + h; $('#popupBar').classList.remove('hidden'); drawSaveBar(); });
document.addEventListener('keydown', e => {
  if (!e.metaKey) return;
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
    <div class="row" style="align-items:flex-end"><div class="grow"><div class="eb">LIBRARY</div><h1>Everything you saved</h1></div>
      <label class="search"><svg viewBox="0 0 24 24" style="color:var(--muted)"><circle cx="11" cy="11" r="7"/><path d="M20 20l-4-4"/></svg><input id="libQ" placeholder="Search by name or site" value="${esc(st.libQ)}"></label></div>
    <div class="chips">${kinds.map(([k, l]) => { const n = k === 'all' ? saved.length : saved.filter(i => kindOfItem(i) === k).length; return k === 'all' || n ? `<button class="chip ${st.libFilter === k ? 'sel' : ''}" data-k="${k}">${l} · ${n}</button>` : ''; }).join('')}<span class="grow"></span><button class="ghost" id="openFolder">${ICON.folder}Open folder</button></div>
    ${shown.length ? `<div class="grid">${shown.map(i => `<div class="tile" data-open="${i.id}"><div class="t k-${kindOfItem(i)}"><span>${kindOfItem(i).toUpperCase()}</span></div><div class="b"><b title="${esc(i.fileName || i.title)}">${esc(i.fileName || i.title)}</b>
      <span class="small">${[fmtSize(i.total), new Date(i.finishedAt).toLocaleDateString(undefined, { day: 'numeric', month: 'short' })].join(' · ')}</span>
      <div class="acts"><button class="ib" data-act="open" data-id="${i.id}" title="Open">${ICON.play}</button><button class="ib" data-act="reveal" data-id="${i.id}" title="Show in Finder">${ICON.folder}</button><button class="ib" data-act="copy" data-id="${i.id}" title="Copy link">${ICON.link}</button><button class="ib" data-act="del" data-id="${i.id}" title="Move to Trash">${ICON.trash}</button></div></div></div>`).join('')}</div>`
      : `<div class="card mut">${saved.length ? 'No files match.' : 'Nothing saved yet. Paste a link on Home or find a video in the Browser.'}</div>`}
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
  $('#page-vpn').innerHTML = `<div class="wrap">
    <div><div class="eb">PRIVACY</div><h1>Browse privately, anywhere.</h1><div class="mut" style="font-size:16px">Protect public Wi-Fi and reach sites your network blocks.</div></div>
    <div class="row" style="align-items:stretch;gap:22px;flex-wrap:wrap">
      <div class="card" style="flex:3 1 440px;display:flex;flex-direction:column;align-items:center;gap:20px;padding:32px;text-align:center">
        <span class="chip"><span class="dot" style="background:${on ? 'var(--green)' : 'var(--violet)'}"></span>Free · powered by the Tor network</span>
        <button class="orb ${on ? 'on' : wait ? 'wait' : ''}" id="orb" title="${on ? 'Disconnect' : 'Connect'}">${ICON.power}</button>
        <div><div style="font-size:28px;font-weight:800;color:${on ? 'var(--mint)' : '#fff'}">${on ? 'Protected' : wait ? `Connecting… ${v.progress}%` : v.state === 'error' ? "Couldn't connect" : 'Not connected'}</div>
        <div class="mut" style="margin-top:6px">${esc(on ? `Connected ${clock} · ${v.message}` : wait ? (v.message || 'Building a private route…') + ' (the first connection can take up to a minute)' : v.state === 'error' ? v.message : 'Click the button to connect')}</div></div>
        ${wait ? `<div class="bar" style="width:60%"><i style="width:${v.progress}%"></i></div>` : ''}
      </div>
      <div class="card" style="flex:2 1 320px;display:flex;flex-direction:column;gap:12px">
        <h2 style="font-size:18px">What the VPN does</h2>
        ${['Hides your browsing from your Wi-Fi or network', 'Opens sites your school, office or network blocks', 'Covers the SaSri browser and all downloads, except torrents', 'Free, with no sign-up and no data limit'].map(t => `<div class="row"><span style="width:10px;height:10px;border-radius:50%;background:var(--grad)"></span><span class="mut" style="color:var(--soft)">${t}</span></div>`).join('')}
        <div class="setrow" style="margin-top:8px"><span class="grow">Connect when SaSri opens</span><button class="sw ${st.prefs.vpnAuto ? 'on' : ''}" id="vpnAuto"></button></div>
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
  const sw = (k, label, sub) => `<div class="setrow"><span class="grow">${label}${sub ? `<div class="small">${sub}</div>` : ''}</span><button class="sw ${p[k] ? 'on' : ''}" data-sw="${k}"></button></div>`;
  const step = (k, label, min, max, fmt) => `<div class="setrow"><span class="grow">${label}</span><div class="step"><button data-st="${k}" data-d="-1" data-min="${min}" data-max="${max}">−</button><b>${fmt ? fmt(p[k]) : p[k]}</b><button data-st="${k}" data-d="1" data-min="${min}" data-max="${max}">+</button></div></div>`;
  const pills = (k, opts) => `<div class="chips" style="margin:6px 0 10px">${opts.map(([v, l]) => `<button class="chip ${p[k] === v ? 'sel' : ''}" data-pk="${k}" data-pv='${JSON.stringify(v)}'>${l}</button>`).join('')}</div>`;
  $('#page-settings').innerHTML = `<div class="wrap"><div><div class="eb">SETTINGS</div><h1>Make it work your way</h1></div>
    <div class="grid" style="grid-template-columns:repeat(auto-fill,minmax(360px,1fr));align-items:start">
      <div class="card"><h2 style="font-size:18px;margin-bottom:8px">Speed</h2>${step('maxFiles', 'Files at the same time', 1, 10)}${step('connections', 'Connections per file', 1, 32)}${step('speedLimitMB', 'Speed limit', 0, 100, v => v ? v + ' MB/s' : 'Off')}${sw('autoPaste', 'Auto-paste copied links')}</div>
      <div class="card"><h2 style="font-size:18px">Quality</h2><div class="mut" style="margin-top:8px">Usual video quality</div>${pills('quality', [[0, 'Best'], [2160, '4K'], [1080, '1080p'], [720, '720p'], [480, '480p']])}<div class="mut">Subtitle language</div>${pills('subsLang', [['en', 'English'], ['ta', 'தமிழ்'], ['hi', 'हिन्दी']])}</div>
      <div class="card"><h2 style="font-size:18px">Browser and privacy</h2>${sw('adBlock', 'Block ads and trackers')}${sw('popupBlock', 'Block pop-ups', 'Pop-ups to other sites are stopped; you can still open them')}${sw('vpnAuto', 'Connect VPN when SaSri opens')}<div class="small" style="margin-top:8px">Search engine: Google</div></div>
      <div class="card"><h2 style="font-size:18px">Saving</h2><div class="small" style="margin:8px 0 12px;word-break:break-all">${esc(p.folder)}</div><div class="row"><button class="ghost" id="chooseFolder">Choose folder…</button><button class="ghost v" id="openFolder2">Open</button></div></div>
      <div class="card"><h2 style="font-size:18px">About</h2><div class="mut" style="margin-top:8px">SaSri Flow Downloader ${esc(st.version || '')} for Mac</div><div class="small" style="margin-top:6px">Download only what you own or have permission to save. Private and copy-protected videos are not supported.</div></div>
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
  $('#ver').textContent = `Version ${st.version} for Mac`;
  go('home');
  setTimeout(() => { $('#splash').style.opacity = 0; setTimeout(() => $('#splash').remove(), 400); }, 1300);
  setInterval(async () => { st.tools = await S.tools(); st.disk = await S.disk(); }, 5000);
})();
