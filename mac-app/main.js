'use strict';
const { app, BrowserWindow, ipcMain, shell, dialog, clipboard, session, Notification, Menu, net: _net, powerSaveBlocker } = require('electron');
const path = require('path');
const fs = require('fs');
const { spawn, execFile } = require('child_process');
const engine = require('./engine');
const adblock = require('./adblock');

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
  const { id, tmp } = engine.webStart({ url, title: name, fileName: name, total: item.getTotalBytes(), label: 'Browser', priv: isPrivate(s), referrer: page || null },
    { pause: () => item.pause(), resume: () => item.resume(), cancel: () => { try { item.cancel(); } catch {} } }, reuse);
  item.setSavePath(tmp); // must happen before this handler returns, or a save dialog opens
  const wcId = wc && !wc.isDestroyed() ? wc.id : null;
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
  item.once('done', (_ev, state) => {
    if (state === 'completed') {
      if (reuse && /html/.test(item.getMimeType()) && !/\.html?$/i.test(name)) return engine.webFail(id, 'This link has expired. Open the page and click download again.');
      engine.webDone(id, tmp);
    } else if (state !== 'cancelled') engine.webFail(id, "The site stopped this download. Open the page and click download again.");
  });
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

app.on('web-contents-created', (_e, wc) => {
  if (wc.getType() !== 'webview') return;
  setupSession(wc.session);
  // Pop-ups: never open on their own. Same-site links become a new tab; others are offered.
  wc.setWindowOpenHandler(({ url }) => {
    const p = engine.getPrefs();
    let host = ''; try { host = new URL(url).host; } catch {}
    const opener = (() => { try { return new URL(wc.getURL()).host; } catch { return ''; } })();
    if (url.startsWith('magnet:')) { addMagnet(url); return { action: 'deny' }; }
    if (!/^https?:/.test(url)) return { action: 'deny' };
    // A new window that is really a file: download it instead of stopping it as a pop-up.
    if (!adblock.isAdHost(host) && isFileUrl(url)) { wc.downloadURL(url, { headers: { Referer: wc.getURL() } }); return { action: 'deny' }; }
    if (!p.popupBlock) send('web-open-tab', { wc: wc.id, url });
    else if (adblock.isAdHost(host)) send('web-blocked', { wc: wc.id });
    else if (adblock.site(host) === adblock.site(opener)) send('web-open-tab', { wc: wc.id, url });
    else send('web-popup', { wc: wc.id, url });
    return { action: 'deny' };
  });
  const guard = (e, url, isMain) => {
    if (isMain === false) return;
    if (url.startsWith('magnet:')) { e.preventDefault(); addMagnet(url); return; }
    if (!/^(https?|about|blob|data):/.test(url)) { e.preventDefault(); return; }
    let host = ''; try { host = new URL(url).host; } catch {}
    if (engine.getPrefs().adBlock && adblock.isAdHost(host)) { e.preventDefault(); send('web-blocked', { wc: wc.id }); }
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
  if (fs.existsSync(torBin())) return;
  vpn.message = 'Downloading the VPN engine (first time only)…'; vpnEmit();
  const arch = process.arch === 'arm64' ? 'aarch64' : 'x86_64';
  const list = await (await fetch('https://dist.torproject.org/torbrowser/')).text();
  const cmp = (a, b) => { const x = a.split('.').map(Number), y = b.split('.').map(Number); for (let i = 0; i < 3; i++) { if ((x[i] || 0) !== (y[i] || 0)) return (y[i] || 0) - (x[i] || 0); } return 0; };
  const versions = [...new Set([...list.matchAll(/href="(\d+\.\d+(?:\.\d+)?)\/"/g)].map(m => m[1]))].sort(cmp);
  let ok = false;
  for (const v of versions.slice(0, 4)) {
    const url = `https://dist.torproject.org/torbrowser/${v}/tor-expert-bundle-${WIN ? 'windows-x86_64' : 'macos-' + arch}-${v}.tar.gz`;
    const res = await fetch(url);
    if (!res.ok) continue;
    fs.mkdirSync(torDir(), { recursive: true });
    const tgz = path.join(torDir(), 'tor.tar.gz');
    fs.writeFileSync(tgz, Buffer.from(await res.arrayBuffer()));
    await new Promise((r, j) => execFile(WIN ? path.join(process.env.SystemRoot || 'C:\\Windows', 'System32', 'tar.exe') : '/usr/bin/tar', ['-xzf', tgz, '-C', torDir()], e => e ? j(e) : r()));
    fs.rmSync(tgz, { force: true });
    if (!WIN) await new Promise(r => execFile('/usr/bin/xattr', ['-cr', torDir()], () => r()));
    ok = fs.existsSync(torBin());
    if (ok) { fs.chmodSync(torBin(), 0o755); break; }
  }
  if (!ok) throw new Error('Could not download the VPN engine');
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
