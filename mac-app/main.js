'use strict';
const { app, BrowserWindow, ipcMain, shell, dialog, clipboard, session, Notification, Menu, net: _net, powerSaveBlocker } = require('electron');
const path = require('path');
const fs = require('fs');
const { spawn, execFile } = require('child_process');
const engine = require('./engine');
const adblock = require('./adblock');
const tools = require('./tools');

const { dataFolder } = require('./package.json');
if (dataFolder) app.setPath('userData', path.join(app.getPath('appData'), dataFolder));

let win = null;
let psb = null;
const MEDIA = /\.(mp4|webm|m4v|mov|m3u8|mp3|m4a)(\?|$)/i;

// ---------- window ----------
function createWindow() {
  win = new BrowserWindow({
    width: 1340, height: 880, minWidth: 1080, minHeight: 700, backgroundColor: '#081012', show: false,
    ...(process.platform === 'win32' ? { titleBarStyle: 'hidden', titleBarOverlay: { color: '#00000000', symbolColor: '#C9D8D6', height: 40 } } : { titleBarStyle: 'hiddenInset', trafficLightPosition: { x: 18, y: 18 } }), title: 'SaSri Flow Downloader',
    webPreferences: { preload: path.join(__dirname, 'preload.js'), webviewTag: true, contextIsolation: true, sandbox: false },
  });
  win.loadFile(path.join(__dirname, 'ui', 'index.html'));
  win.once('ready-to-show', () => win.show());
  if (process.env.SASRI_SHOT) shoot();
  win.on('focus', () => send('focus'));
  win.webContents.setWindowOpenHandler(({ url }) => { if (/^https?:/.test(url)) shell.openExternal(url); return { action: 'deny' }; });
}
async function shoot() {
  const pages = (process.env.SASRI_SHOT || 'home').split(',');
  await new Promise(r => setTimeout(r, 2500));
  for (const p of pages) {
    const js = p.includes(':') ? "go('browser'); Tabs.add(false, " + JSON.stringify(p.split(':').slice(1).join(':')) + ")" : "go(" + JSON.stringify(p) + ")";
    await win.webContents.executeJavaScript(js).catch(e => console.log('js err', e));
    await new Promise(r => setTimeout(r, p.includes(':') ? 6000 : 1200));
    const img = await win.webContents.capturePage();
    fs.writeFileSync(path.join(process.env.SASRI_SHOT_DIR || '/tmp', p.split(':')[0] + '.png'), img.toPNG());
  }
  app.quit();
}
function send(ch, data) { if (win && !win.isDestroyed()) win.webContents.send(ch, data); }

// ---------- browser sessions: ad blocking, media finder, VPN proxy ----------
const sessions = new Set();
function setupSession(s) {
  if (sessions.has(s)) return;
  sessions.add(s);
  s.setUserAgent(engine.UA);
  s.registerPreloadScript({ type: 'frame', filePath: path.join(__dirname, 'page-preload.js') });
  s.webRequest.onBeforeRequest({ urls: ['<all_urls>'] }, (d, cb) => {
    const p = engine.getPrefs();
    if (p.adBlock && d.resourceType !== 'mainFrame' && adblock.isAdUrl(d.url)) {
      send('web-blocked', { wc: d.webContentsId });
      return cb({ cancel: true });
    }
    if (d.resourceType === 'media' || MEDIA.test(d.url)) send('web-media', { wc: d.webContentsId, url: d.url });
    cb({});
  });
  s.on('will-download', (_e, item, wc) => captureDownload(s, item, wc));
  if (vpn.state === 'on') s.setProxy({ proxyRules: 'socks5://127.0.0.1:19050' });
}

// ---------- files clicked in the built-in browser ----------
const retries = new Map(); // url -> id of the list entry being started again
const isPrivate = s => s !== session.fromPartition('persist:web');
function captureDownload(s, item, wc) {
  const chain = item.getURLChain();
  const url = chain[0] || item.getURL();
  const reuse = retries.get(url); retries.delete(url);
  const name = engine.cleanName(item.getFilename());
  const page = (() => { try { return wc && !wc.isDestroyed() ? wc.getURL() : ''; } catch { return ''; } })();
  const { key, tmp } = engine.webTemp();
  item.setSavePath(tmp); // must happen before this handler returns, or a save dialog opens
  const wcId = wc && !wc.isDestroyed() ? wc.id : null;
  const info = { url, title: name, fileName: name, total: item.getTotalBytes(), label: 'Browser', web: true, priv: isPrivate(s), referrer: page || null };
  const have = reuse ? null : engine.duplicateOf(info);
  if (!have) return trackDownload(item, info, tmp, key, reuse, wcId, page);
  // Already downloaded: hold it until the person decides.
  item.pause();
  let ended = null; item.once('done', (_ev, state) => { ended = state; });
  const ask = require('crypto').randomUUID();
  asking.set(ask, again => {
    if (!again) { try { item.cancel(); } catch {} fs.rm(path.dirname(tmp), { recursive: true, force: true }, () => {}); return; }
    trackDownload(item, info, tmp, key, null, wcId, page, ended);
    if (!ended) item.resume();
  });
  send('web-duplicate', { ask, wc: wcId, name, have, blank: !page || page === 'about:blank' });
}
const asking = new Map();
ipcMain.handle('web-duplicate-answer', (_e, ask, again) => { const f = asking.get(ask); asking.delete(ask); if (f) f(!!again); });
function trackDownload(item, info, tmp, key, reuse, wcId, page, ended) {
  const name = info.fileName;
  const id = engine.webStart(info, { pause: () => item.pause(), resume: () => item.resume(), cancel: () => { try { item.cancel(); } catch {} } }, key, reuse);
  send('web-download', { wc: wcId, id, name, blank: !page || page === 'about:blank' });
  let last = 0, lastT = Date.now(), avg = 0;
  item.on('updated', (_ev, state) => {
    if (state === 'interrupted') return engine.webFail(id, 'Connection lost. Press Try again to continue.', item.canResume());
    const got = item.getReceivedBytes(), now = Date.now();
    if (now - lastT < 400) return;
    const inst = Math.max(0, got - last) * 1000 / (now - lastT);
    avg = avg ? avg * 0.7 + inst * 0.3 : inst; last = got; lastT = now;
    engine.webProgress(id, got, item.getTotalBytes(), Math.round(avg));
  });
  const done = state => {
    if (state === 'completed') {
      if (reuse && /html/.test(item.getMimeType()) && !/\.html?$/i.test(name)) return engine.webFail(id, 'This link has expired. Open the page and click download again.');
      engine.webDone(id, tmp);
    } else if (state !== 'cancelled') engine.webFail(id, "The site stopped this download. Open the page and click download again.");
  };
  if (ended) done(ended); else item.once('done', (_ev, state) => done(state));
}
engine.onWebRetry(it => {
  if (it.priv || !/^https?:/.test(it.url)) return engine.webFail(it.id, 'Open the page and click download again.');
  const s = session.fromPartition('persist:web'); setupSession(s);
  retries.set(it.url, it.id);
  s.downloadURL(it.url, it.referrer ? { headers: { Referer: it.referrer } } : undefined);
});

const isFileUrl = u => { try { return engine.FILE_EXT.test(new URL(u).pathname); } catch { return false; } };
function addMagnet(url) {
  const dn = /[?&]dn=([^&]+)/.exec(url); let title = 'Torrent';
  if (dn) try { title = decodeURIComponent(dn[1].replace(/\+/g, ' ')); } catch {}
  engine.add({ url, title, torrent: true, label: 'Torrent' });
  send('web-download', { wc: null, name: title });
}

// ---------- links and pop-ups ----------
const clicks = new Map(); // tab -> what the person last clicked: { href, form, t }
const popped = new Map(); // tab -> when it last tried to open a pop-up
ipcMain.on('page-click', (e, d) => { clicks.set(e.sender.id, { href: d && d.href ? String(d.href) : null, form: !!(d && d.form), t: Date.now() }); e.returnValue = 0; });
const hostOf = u => { try { return new URL(u).host; } catch { return ''; } };
const sameLink = (c, url) => !!c.href && Date.now() - c.t < 3000 && (c.href === url || (c.form && c.href.split('?')[0] === url.split('?')[0]));
const PROGRAM = /\.(exe|msi|apk|dmg|pkg|bat|cmd|scr|com|vbs|js|jar|ps1|appx|deb|rpm|sh)$/i;
function blockPopup(wc, url) { popped.set(wc.id, Date.now()); send('web-blocked', { wc: wc.id, popup: url }); }
async function pageWantsWindow(wc, d) {
  const url = d.url, c = clicks.get(wc.id);
  const recent = !!c && Date.now() - c.t < 3000, chosen = recent && sameLink(c, url);
  if (url.startsWith('magnet:')) { if (recent) addMagnet(url); return; }
  if (!/^(https?|blob):/.test(url)) return;
  if (!engine.getPrefs().popupBlock) { send('web-open-tab', { wc: wc.id, url }); return; }
  if (adblock.isAdHost(hostOf(url))) return blockPopup(wc, url);
  const referer = { headers: { Referer: wc.getURL() } };
  if (chosen) {
    if (isFileUrl(url)) wc.downloadURL(url, referer);
    else if (d.disposition === 'background-tab') send('web-open-tab', { wc: wc.id, url });
    else wc.loadURL(url, { httpReferrer: wc.getURL(), ...(d.postBody ? { postData: d.postBody.data, extraHeaders: 'Content-Type: ' + d.postBody.contentType } : {}) }).catch(() => {});
    return;
  }
  // Opened by a script. Download buttons do this too, so look whether it is a file, but never accept a program this way.
  if (!recent) return blockPopup(wc, url);
  if (url.startsWith('blob:')) { wc.downloadURL(url); return; }
  popped.set(wc.id, Date.now());
  let name = decodeURIComponent((() => { try { return new URL(url).pathname; } catch { return ''; } })());
  let file = isFileUrl(url);
  if (!file) try { const h = await engine.head(url); file = !h.isPage; name = h.fileName || name; } catch {}
  if (wc.isDestroyed()) return;
  if (file && !PROGRAM.test(name)) wc.downloadURL(url, referer); else blockPopup(wc, url);
}

app.on('web-contents-created', (_e, wc) => {
  if (wc.getType() !== 'webview') return;
  const id = wc.id;
  setupSession(wc.session);
  wc.once('destroyed', () => { clicks.delete(id); popped.delete(id); });
  // Pages never open tabs or windows by themselves.
  //   a link the person clicked       opens in the same tab (Ctrl, Cmd or middle click: a new tab)
  //   a script opening a file         downloads it
  //   anything else                   is a pop-up ad: stopped and counted, nothing appears
  wc.setWindowOpenHandler(d => { pageWantsWindow(wc, d); return { action: 'deny' }; });
  const guard = (e, url, isMain) => {
    if (isMain === false) return;
    if (url.startsWith('magnet:')) { e.preventDefault(); addMagnet(url); return; }
    if (!/^(https?|about|blob|data):/.test(url)) { e.preventDefault(); return; }
    let host = ''; try { host = new URL(url).host; } catch {}
    if (engine.getPrefs().adBlock && adblock.isAdHost(host)) { e.preventDefault(); send('web-blocked', { wc: wc.id }); return; }
    // Some ads open the real page in a pop-up and swap this tab for the ad: stop that jump too.
    const pop = popped.get(wc.id), c = clicks.get(wc.id);
    if (pop && Date.now() - pop < 2000 && adblock.site(host) !== adblock.site(hostOf(wc.getURL())) && !(c && sameLink(c, url))) { e.preventDefault(); blockPopup(wc, url); }
  };
  wc.on('will-navigate', (e, url) => guard(e, url, true));
  wc.on('will-redirect', (e, url, _inPlace, isMain) => guard(e, url, isMain));
});

// ---------- VPN (Tor) ----------
const vpn = { state: 'off', progress: 0, message: '', since: 0, proc: null };
function vpnEmit() { send('vpn', { state: vpn.state, progress: vpn.progress, message: vpn.message, since: vpn.since }); }
const torDir = () => path.join(app.getPath('userData'), 'bin', 'tor');
const WIN = process.platform === 'win32';
const torBin = () => path.join(torDir(), 'tor', WIN ? 'tor.exe' : 'tor');

async function ensureTor() {
  const stamp = path.join(torDir(), 'version');
  try { if (fs.existsSync(torBin()) && fs.readFileSync(stamp, 'utf8') === tools.TOR_VERSION) return; } catch {}
  vpn.message = 'Downloading the VPN engine (first time only)…'; vpnEmit();
  const bundle = await tools.fetchTor(); // throws if the file isn't the published one
  fs.rmSync(torDir(), { recursive: true, force: true });
  fs.mkdirSync(torDir(), { recursive: true });
  const tgz = path.join(torDir(), 'tor.tar.gz');
  fs.writeFileSync(tgz, bundle);
  await new Promise((r, j) => execFile(WIN ? path.join(process.env.SystemRoot || 'C:\\Windows', 'System32', 'tar.exe') : '/usr/bin/tar', ['-xzf', tgz, '-C', torDir()], e => e ? j(e) : r()));
  fs.rmSync(tgz, { force: true });
  if (!fs.existsSync(torBin())) throw new Error('Could not set up the VPN engine');
  fs.chmodSync(torBin(), 0o755);
  fs.writeFileSync(stamp, tools.TOR_VERSION);
}

async function vpnStart() {
  if (vpn.state === 'on' || vpn.state === 'connecting') return;
  vpn.state = 'connecting'; vpn.progress = 0; vpn.message = 'Starting…'; vpnEmit();
  try {
    await ensureTor();
    const data = path.join(app.getPath('userData'), 'tor-data');
    fs.mkdirSync(data, { recursive: true });
    const dir = path.dirname(torBin());
    vpn.proc = spawn(torBin(), ['--SocksPort', '19050', '--HTTPTunnelPort', '19051', '--DataDirectory', data, '--ClientOnly', '1', '--AvoidDiskWrites', '1'],
      { cwd: dir, env: { ...process.env, DYLD_LIBRARY_PATH: dir } });
    vpn.proc.stdout.on('data', d => {
      const m = /Bootstrapped (\d+)%[^:]*:?\s*(.*)/.exec(d.toString());
      if (!m) return;
      vpn.progress = Number(m[1]); vpn.message = (m[2] || '').trim();
      if (vpn.progress >= 100 && vpn.state !== 'on') {
        vpn.state = 'on'; vpn.since = Date.now(); vpn.message = 'Connected through the Tor network';
        for (const s of sessions) s.setProxy({ proxyRules: 'socks5://127.0.0.1:19050' });
        engine.setProxy('http://127.0.0.1:19051', 'socks5://127.0.0.1:19050');
      }
      vpnEmit();
    });
    vpn.proc.on('exit', () => { if (vpn.state !== 'off') vpnStop('The VPN stopped. Tap to connect again.'); });
    setTimeout(() => { if (vpn.state === 'connecting') vpnStop("Couldn't connect. Check your internet connection and try again."); }, 150000);
  } catch (e) {
    vpnStop(e.message);
  }
}

function vpnStop(error) {
  if (vpn.proc) { try { vpn.proc.kill(); } catch {} vpn.proc = null; }
  for (const s of sessions) s.setProxy({ proxyRules: '' });
  engine.setProxy(null, null);
  vpn.state = error ? 'error' : 'off'; vpn.progress = 0; vpn.message = error || ''; vpn.since = 0;
  vpnEmit();
}

// ---------- app ----------
app.whenReady().then(() => {
  engine.init(app.getPath('userData'), items => {
    send('items', items);
    const active = items.filter(i => i.status === 'running').length;
    if (process.platform === 'darwin' && app.dock) app.dock.setBadge(active ? String(active) : '');
    if (active && psb === null) psb = powerSaveBlocker.start('prevent-app-suspension');
    if (!active && psb !== null) { powerSaveBlocker.stop(psb); psb = null; }
  }, it => {
    if (Notification.isSupported()) new Notification({ title: 'Download complete', body: it.fileName || it.title, silent: false }).show();
  });
  createWindow();
  if (engine.getPrefs().vpnAuto) vpnStart();
  setTimeout(() => engine.updateTools(), 20000);
  app.on('activate', () => { if (BrowserWindow.getAllWindows().length === 0) createWindow(); });
});
app.on('window-all-closed', () => { if (vpn.proc) try { vpn.proc.kill(); } catch {} app.quit(); });
app.on('before-quit', () => { if (vpn.proc) try { vpn.proc.kill(); } catch {} });

// ---------- IPC ----------
ipcMain.handle('items', () => engine.getItems());
ipcMain.handle('prefs', () => engine.getPrefs());
ipcMain.handle('set-prefs', (_e, p) => engine.setPrefs(p));
ipcMain.handle('probe', (_e, u) => engine.probe(u));
// "Save" in the browser: look at the link with the tab's own sign-in, so members-only files aren't mistaken for a login page.
const tabContents = id => { const { webContents } = require('electron'); const wc = Number.isInteger(id) ? webContents.fromId(id) : null; return wc && wc.getType() === 'webview' ? wc : null; };
ipcMain.handle('web-probe', async (_e, wcId, url) => {
  const wc = tabContents(wcId);
  if (wc && /^https?:/.test(url)) {
    try { const h = await engine.head(url, (u, o) => wc.session.fetch(u, { ...o, credentials: 'include' })); if (!h.isPage) return { kind: 'direct', url, head: h, web: true }; } catch {}
  }
  return engine.probe(url);
});
ipcMain.handle('web-download', (_e, wcId, url) => {
  const wc = tabContents(wcId);
  if (!wc || !/^https?:/.test(url)) return false;
  wc.downloadURL(url, { headers: { Referer: wc.getURL() } });
  return true;
});
ipcMain.handle('duplicates', (_e, list) => list.map(p => engine.duplicateOf(p)));
ipcMain.handle('add', (_e, list) => engine.add(list));
ipcMain.handle('pause', (_e, id) => engine.pause(id));
ipcMain.handle('resume', (_e, id) => engine.resume(id));
ipcMain.handle('remove', (_e, id, del) => engine.remove(id, del));
ipcMain.handle('open-file', (_e, p) => p && shell.openPath(p));
ipcMain.handle('reveal', (_e, p) => p && shell.showItemInFolder(p));
ipcMain.handle('open-folder', () => shell.openPath(engine.folder()));
ipcMain.handle('clipboard', () => clipboard.readText());
ipcMain.handle('copy', (_e, t) => clipboard.writeText(t));
ipcMain.handle('tools', () => engine.toolStatus());
ipcMain.handle('disk', async () => { try { const s = await fs.promises.statfs(app.getPath('home')); return { free: s.bavail * s.bsize, total: s.blocks * s.bsize }; } catch { return { free: 0, total: 0 }; } });
ipcMain.handle('choose-folder', async () => {
  const r = await dialog.showOpenDialog(win, { properties: ['openDirectory', 'createDirectory'] });
  if (r.canceled || !r.filePaths[0]) return engine.getPrefs();
  return engine.setPrefs({ folder: r.filePaths[0] });
});
ipcMain.handle('choose-torrent', async () => {
  const r = await dialog.showOpenDialog(win, { properties: ['openFile'], filters: [{ name: 'Torrent', extensions: ['torrent'] }] });
  if (r.canceled || !r.filePaths[0]) return null;
  const dir = path.join(app.getPath('userData'), 'torrents'); fs.mkdirSync(dir, { recursive: true });
  const dest = path.join(dir, Date.now() + '-' + path.basename(r.filePaths[0]));
  fs.copyFileSync(r.filePaths[0], dest);
  return { path: dest, name: path.basename(r.filePaths[0], '.torrent') };
});
ipcMain.handle('vpn', () => ({ state: vpn.state, progress: vpn.progress, message: vpn.message, since: vpn.since }));
ipcMain.handle('vpn-toggle', () => { if (vpn.state === 'on' || vpn.state === 'connecting') vpnStop(); else vpnStart(); });
ipcMain.handle('version', () => app.getVersion());

// Open magnet links and .torrent files handed to the app by macOS.
app.setAsDefaultProtocolClient('magnet');
const whenReady = f => app.isReady() ? setTimeout(f, 50) : app.once('ready', () => setTimeout(f, 1500));
app.on('open-url', (e, url) => { e.preventDefault(); if (url.startsWith('magnet:')) whenReady(() => addMagnet(url)); });
app.on('open-file', (e, file) => { e.preventDefault(); openTorrentFile(file); });
// Windows passes links and files as command-line arguments, to the copy that is already open if there is one.
if (process.platform === 'win32') {
  const fromArgs = argv => argv.slice(1).forEach(a => { if (a.startsWith('magnet:')) whenReady(() => addMagnet(a)); else if (/\.torrent$/i.test(a) && fs.existsSync(a)) openTorrentFile(a); });
  if (!app.requestSingleInstanceLock()) app.quit();
  else {
    fromArgs(process.argv);
    app.on('second-instance', (_e, argv) => { if (win && !win.isDestroyed()) { if (win.isMinimized()) win.restore(); win.focus(); } fromArgs(argv); });
  }
}
function openTorrentFile(file) {
  if (!file.endsWith('.torrent')) return;
  const run = () => {
    const dir = path.join(app.getPath('userData'), 'torrents'); fs.mkdirSync(dir, { recursive: true });
    const dest = path.join(dir, Date.now() + '-' + path.basename(file)); fs.copyFileSync(file, dest);
    engine.add({ url: dest, title: path.basename(file, '.torrent'), torrent: true, label: 'Torrent' });
  };
  whenReady(run);
}
