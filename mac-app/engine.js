// SaSri Flow Downloader – download engine (runs in Electron's main process, plain Node).
'use strict';
const fs = require('fs');
const fsp = fs.promises;
const path = require('path');
const os = require('os');
const crypto = require('crypto');
const { spawn, execFile } = require('child_process');

const UA = 'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Safari/605.1.15';
const FILE_EXT = /\.(mp4|m4v|mkv|webm|mov|mp3|m4a|aac|flac|wav|ogg|opus|zip|rar|7z|apk|pdf|iso|exe|dmg|pkg|jpg|jpeg|png|gif|epub|docx?|xlsx?|pptx?|torrent)$/i;

let dataDir, binDir, workRoot, storeFile, prefsFile;
let items = [];
let prefs = {};
let notify = () => {};
let onDone = () => {};
const jobs = new Map(); // id -> { abort, proc }
let lastSave = 0;
let online = true;
let tools = { state: 'unknown', message: '' };
let toolsPromise = null;
let proxyHttp = null, proxySocks = null, proxyAgent = null;

/** While the VPN is on, downloads go through it (torrents excepted). */
function setProxy(http, socks) {
  proxyHttp = http; proxySocks = socks;
  try { proxyAgent = http ? new (require('undici').ProxyAgent)(http) : null; } catch { proxyAgent = null; }
}
function xfetch(url, opts = {}) {
  if (proxyAgent) return require('undici').fetch(url, { ...opts, dispatcher: proxyAgent });
  return fetch(url, opts);
}

const DEFAULT_PREFS = {
  maxFiles: 3, connections: 16, quality: 1080, autoPaste: true, adBlock: true, popupBlock: true, vpnAuto: false,
  subsLang: 'en', speedLimitMB: 0, folder: path.join(os.homedir(), 'Downloads', 'SaSri'),
};

// ---------- setup & persistence ----------
function init(dir, onChange, onFinished) {
  dataDir = dir;
  binDir = path.join(dir, 'bin');
  workRoot = path.join(dir, 'work');
  storeFile = path.join(dir, 'downloads.json');
  prefsFile = path.join(dir, 'prefs.json');
  fs.mkdirSync(binDir, { recursive: true });
  fs.mkdirSync(workRoot, { recursive: true });
  notify = onChange || notify;
  onDone = onFinished || onDone;
  try { prefs = { ...DEFAULT_PREFS, ...JSON.parse(fs.readFileSync(prefsFile, 'utf8')) }; } catch { prefs = { ...DEFAULT_PREFS }; }
  try {
    items = JSON.parse(fs.readFileSync(storeFile, 'utf8')).map(i =>
      // A browser download lives inside the browser session, so it can't silently continue after a restart: offer "Resume" instead.
      i.web && i.status !== 'done' ? { ...i, status: 'paused', speed: 0, error: null }
        : (i.status === 'running' || i.status === 'waiting') ? { ...i, status: 'queued', speed: 0 } : i);
  } catch { items = []; }
  if (fs.existsSync(path.join(binDir, toolName('yt-dlp')))) tools = { state: 'ready', message: '' };
  setTimeout(schedule, 800);
}

function save(force) {
  const now = Date.now();
  if (!force && now - lastSave < 2000) return;
  lastSave = now;
  try { fs.writeFileSync(storeFile + '.tmp', JSON.stringify(items)); fs.renameSync(storeFile + '.tmp', storeFile); } catch {}
}

function emit() { notify(items); }

function getItems() { return items; }
function get(id) { return items.find(i => i.id === id); }
function update(id, patch, force) {
  const i = items.findIndex(x => x.id === id);
  if (i < 0) return;
  items[i] = { ...items[i], ...(typeof patch === 'function' ? patch(items[i]) : patch) };
  save(force);
  emit();
}

function getPrefs() { return prefs; }
function setPrefs(p) {
  prefs = { ...prefs, ...p };
  try { fs.writeFileSync(prefsFile, JSON.stringify(prefs, null, 1)); } catch {}
  schedule();
  return prefs;
}
function folder() { fs.mkdirSync(prefs.folder, { recursive: true }); return prefs.folder; }

function setOnline(v) {
  const was = online; online = v;
  if (!was && v) { items.filter(i => i.status === 'waiting').forEach(i => update(i.id, { status: 'queued', error: null })); schedule(); }
}

// ---------- queue ----------
function newItem(p) {
  return {
    id: crypto.randomUUID(), url: p.url, title: p.title || p.url, site: !!p.site, torrent: !!p.torrent, auto: !!p.auto, format: p.format || null,
    audioOnly: !!p.audioOnly, web: !!p.web, priv: !!p.priv, referrer: p.referrer || null, subs: !!p.subs, trimFrom: p.trimFrom || null, trimTo: p.trimTo || null, label: p.label || '',
    status: 'queued', progress: 0, done: 0, total: p.total || 0, speed: 0, eta: -1, fileName: p.fileName || null,
    path: null, error: null, parts: [], createdAt: Date.now() + (p.order || 0), finishedAt: 0,
  };
}

function add(list) {
  const arr = Array.isArray(list) ? list : [list];
  arr.forEach((p, n) => items.unshift(newItem({ ...p, order: n })));
  save(true); emit(); schedule();
}

// ---------- downloads started inside the built-in browser ----------
// Chromium does the transfer, so sign-ins, forms, one-time links and generated files all work.
// We only mirror it into the list. `ctl` is { pause, resume, cancel }.
const web = new Map();
let webRetry = null;
function onWebRetry(f) { webRetry = f; }
function webStart(p, ctl, reuseId) {
  let id = reuseId && get(reuseId) ? reuseId : null;
  if (!id) { const it = newItem({ ...p, web: true }); id = it.id; items.unshift(it); }
  web.set(id, ctl);
  const dir = path.join(workRoot, id);
  fs.mkdirSync(dir, { recursive: true });
  update(id, { status: 'running', error: null, progress: 0, done: 0, speed: 0, eta: -1, fileName: p.fileName, title: p.title, total: p.total || 0 }, true);
  return { id, tmp: path.join(dir, 'data.bin') };
}
function webProgress(id, done, total, speed) {
  const it = get(id); if (!it || it.status !== 'running') return;
  update(id, { done, total: total || it.total, speed, progress: total > 0 ? done / total : 0, eta: total > 0 && speed > 1 ? Math.round((total - done) / speed) : -1 });
}
async function webDone(id, tmp) {
  web.delete(id);
  const it = get(id); if (!it) return;
  try {
    const size = (await fsp.stat(tmp)).size;
    const dest = await finish(tmp, it.fileName);
    fs.rmSync(path.dirname(tmp), { recursive: true, force: true });
    update(id, { status: 'done', path: dest, fileName: path.basename(dest), progress: 1, done: size, total: size, speed: 0, eta: -1, error: null, finishedAt: Date.now() }, true);
    onDone(get(id));
  } catch (e) { update(id, { status: 'failed', speed: 0, error: "Couldn't save the file: " + e.message }, true); }
  schedule();
}
function webFail(id, message, keep) {
  if (!keep) web.delete(id);
  if (get(id)) update(id, { status: 'failed', speed: 0, error: message }, true);
  schedule();
}

function pause(id) {
  const w = web.get(id);
  if (w) { w.pause(); update(id, { status: 'paused', speed: 0 }, true); return; }
  update(id, { status: 'paused', speed: 0 }, true);
  stopJob(id);
  schedule();
}
function resume(id) {
  const it = get(id); if (!it) return;
  const w = web.get(id);
  if (w) { update(id, { status: 'running', error: null }, true); w.resume(); return; }
  if (it.web) { if (webRetry) webRetry(it); return; }
  update(id, { status: 'queued', error: null }, true); schedule();
}

function remove(id, deleteFile) {
  const it = get(id); if (!it) return;
  const w = web.get(id); if (w) { web.delete(id); w.cancel(); }
  stopJob(id);
  fs.rmSync(path.join(workRoot, id), { recursive: true, force: true });
  if (deleteFile && it.path) { try { require('electron').shell.trashItem(it.path); } catch { try { fs.rmSync(it.path, { force: true }); } catch {} } }
  items = items.filter(i => i.id !== id);
  save(true); emit(); schedule();
}

function stopJob(id) {
  const j = jobs.get(id);
  if (!j) return;
  j.stopped = true;
  try { j.abort && j.abort.abort(); } catch {}
  if (j.cleanup) try { j.cleanup(); } catch {}
  if (j.torrent) try { j.torrent.destroy({ destroyStore: false }); } catch {}
  if (j.proc) { try { j.proc.kill('SIGINT'); } catch {} setTimeout(() => { try { j.proc.kill('SIGKILL'); } catch {} }, 1500); }
  jobs.delete(id);
}

function schedule() {
  const running = items.filter(i => i.status === 'running').length;
  const free = prefs.maxFiles - running;
  if (free <= 0) return;
  const queued = items.filter(i => i.status === 'queued').sort((a, b) => a.createdAt - b.createdAt).slice(0, free);
  if (!queued.length) return;
  if (!online) { queued.forEach(q => update(q.id, { status: 'waiting', error: 'Waiting for internet' })); return; }
  for (const q of queued) {
    update(q.id, { status: 'running', error: null }, true);
    const job = { abort: new AbortController(), proc: null, stopped: false };
    jobs.set(q.id, job);
    resolveAuto(q.id).then(() => { const c = get(q.id); return c.torrent ? torrentDownload(q.id, job) : c.site ? ytdlDownload(q.id, job) : httpDownload(q.id, job); })
      .catch(e => {
        const cur = get(q.id);
        if (cur && cur.status === 'running' && !job.stopped) {
          const off = !online;
          update(q.id, { status: off ? 'waiting' : 'failed', speed: 0, error: off ? 'Waiting for internet' : String(e && e.message || e).slice(0, 160) }, true);
        }
      })
      .finally(() => { if (jobs.get(q.id) === job) jobs.delete(q.id); schedule(); });
  }
}

// ---------- plain files ----------
function cleanName(n) {
  const s = String(n || '').replace(/[\\/:*?"<>|\x00-\x1f]/g, '_').replace(/^\.+/, '_').trim() || 'download';
  if (s.length <= 120) return s;
  const ext = path.extname(s).slice(0, 12);
  return s.slice(0, 120 - ext.length) + ext; // shorten the name, never the file type
}

const EXT_BY_MIME = { 'video/mp4': 'mp4', 'video/webm': 'webm', 'audio/mpeg': 'mp3', 'audio/mp4': 'm4a', 'application/pdf': 'pdf', 'application/zip': 'zip',
  'image/jpeg': 'jpg', 'image/png': 'png', 'image/gif': 'gif', 'application/x-apple-diskimage': 'dmg', 'application/vnd.android.package-archive': 'apk' };

async function head(url, fetcher = xfetch) {
  const res = await fetcher(url, { headers: { Range: 'bytes=0-0', 'User-Agent': UA }, redirect: 'follow', signal: AbortSignal.timeout(20000) });
  try { res.body && res.body.cancel(); } catch {}
  if (!res.ok) throw new Error('Server answered ' + res.status);
  const mime = (res.headers.get('content-type') || 'application/octet-stream').split(';')[0].trim();
  const cr = res.headers.get('content-range');
  const ranges = res.status === 206 && !!cr;
  let size = -1;
  if (ranges) size = Number(cr.split('/').pop()) || -1;
  else if (res.headers.get('content-length')) size = Number(res.headers.get('content-length'));
  let name = null;
  const cd = res.headers.get('content-disposition');
  if (cd) {
    const m1 = /filename\*=UTF-8''([^;]+)/i.exec(cd), m2 = /filename="?([^";]+)"?/i.exec(cd);
    try { name = m1 ? decodeURIComponent(m1[1]) : m2 ? m2[1] : null; } catch { name = m2 ? m2[1] : null; }
  }
  if (!name) { try { name = decodeURIComponent(new URL(res.url).pathname.split('/').pop()); } catch {} }
  if (!name) name = 'download';
  if (!name.includes('.') && EXT_BY_MIME[mime]) name += '.' + EXT_BY_MIME[mime];
  return { fileName: cleanName(name), mime, size, ranges, isPage: mime.includes('html'), url: res.url };
}

// Shared speed limiter (bytes per second across all downloads).
const limiter = { start: Date.now(), bytes: 0 };
async function throttle(n) {
  const lim = (prefs.speedLimitMB || 0) * 1048576;
  if (!lim) return;
  limiter.bytes += n;
  const el = (Date.now() - limiter.start) / 1000;
  if (el >= 1) { limiter.start = Date.now(); limiter.bytes = 0; return; }
  if (limiter.bytes > lim) { await new Promise(r => setTimeout(r, (1 - el) * 1000)); limiter.start = Date.now(); limiter.bytes = 0; }
}

async function httpDownload(id, job) {
  let it = get(id);
  const dir = path.join(workRoot, id);
  fs.mkdirSync(dir, { recursive: true });
  if (!it.parts.length || !it.fileName) {
    const h = await head(it.url);
    const n = h.ranges && h.size > 2e6 ? Math.max(1, Math.min(prefs.connections, Math.floor(h.size / 1e6))) : 1;
    let parts;
    if (h.ranges && h.size > 0) {
      const chunk = Math.floor(h.size / n);
      parts = Array.from({ length: n }, (_, i) => ({ start: i * chunk, end: i === n - 1 ? h.size - 1 : (i + 1) * chunk - 1, done: 0 }));
    } else parts = [{ start: 0, end: -1, done: 0 }];
    update(id, x => ({ fileName: h.fileName, total: h.size, parts, title: (!x.title || x.title === x.url) ? h.fileName : x.title }), true);
    it = get(id);
  }
  const file = path.join(dir, 'data.bin');
  const fh = await fsp.open(file, fs.existsSync(file) ? 'r+' : 'w+');
  const parts = it.parts.map(p => ({ ...p }));
  const total = it.total;
  let last = parts.reduce((s, p) => s + p.done, 0), lastT = Date.now(), avg = 0;
  const ticker = setInterval(() => {
    const got = parts.reduce((s, p) => s + p.done, 0);
    const now = Date.now();
    const inst = (got - last) * 1000 / Math.max(1, now - lastT);
    avg = avg ? avg * 0.7 + inst * 0.3 : inst; last = got; lastT = now;
    update(id, { done: got, speed: Math.round(avg), parts: parts.map(p => ({ ...p })), progress: total > 0 ? got / total : 0,
      eta: total > 0 && avg > 1 ? Math.round((total - got) / avg) : -1 });
  }, 500);

  const single = parts.length === 1;
  async function runPart(p) {
    let attempt = 0;
    for (;;) {
      const from = p.start + p.done;
      if (p.end >= 0 && from > p.end) return;
      const headers = { 'User-Agent': UA };
      if (!single && p.end >= 0) headers.Range = `bytes=${from}-${p.end}`;
      else if (from > 0) headers.Range = `bytes=${from}-`;
      try {
        const res = await xfetch(it.url, { headers, redirect: 'follow', signal: job.abort.signal });
        if (!res.ok) throw new Error('Server answered ' + res.status);
        if (from > 0 && res.status !== 206) p.done = 0; // server ignored the range: start this part again
        const reader = res.body.getReader();
        for (;;) {
          const { done, value } = await reader.read();
          if (done) break;
          await fh.write(value, 0, value.length, p.start + p.done);
          p.done += value.length;
          await throttle(value.length);
        }
        return;
      } catch (e) {
        if (job.stopped || job.abort.signal.aborted) throw e;
        attempt++;
        if (attempt > 4 || !online) throw e;
        await new Promise(r => setTimeout(r, 1500 * attempt));
      }
    }
  }
  try {
    await Promise.all(parts.map(runPart));
  } finally {
    clearInterval(ticker);
    await fh.close().catch(() => {});
    if (get(id)) update(id, { parts: parts.map(p => ({ ...p })) }, true);
  }
  const got = parts.reduce((s, p) => s + p.done, 0);
  const dest = await finish(file, get(id).fileName);
  fs.rmSync(dir, { recursive: true, force: true });
  update(id, x => ({ status: 'done', path: dest, fileName: path.basename(dest), progress: 1, done: got, total: x.total > 0 ? x.total : got,
    speed: 0, eta: -1, parts: [], error: null, finishedAt: Date.now() }), true);
  onDone(get(id));
}

async function finish(src, name) {
  const dir = folder();
  const ext = path.extname(name), base = path.basename(name, ext);
  let dest = path.join(dir, name), n = 2;
  while (fs.existsSync(dest)) dest = path.join(dir, `${base} (${n++})${ext}`);
  try { await fsp.rename(src, dest); } catch { await fsp.copyFile(src, dest); await fsp.rm(src, { force: true }); }
  return dest;
}

// ---------- video sites (yt-dlp + ffmpeg) ----------
const WIN = process.platform === 'win32';
function toolName(n) { return WIN ? n + '.exe' : n; }
function ytdlpPath() { return path.join(binDir, toolName('yt-dlp')); }
function ffmpegPath() { return path.join(binDir, toolName('ffmpeg')); }

async function downloadTo(url, dest) {
  const res = await fetch(url, { redirect: 'follow', headers: { 'User-Agent': UA } });
  if (!res.ok) throw new Error('Could not download ' + path.basename(dest) + ' (' + res.status + ')');
  const buf = Buffer.from(await res.arrayBuffer());
  await fsp.writeFile(dest + '.tmp', buf);
  await fsp.rename(dest + '.tmp', dest);
}

function run(cmd, args) {
  return new Promise((resolve, reject) => execFile(cmd, args, { maxBuffer: 64 * 1024 * 1024 }, (e, out, err) => e ? reject(new Error(err || e.message)) : resolve(out)));
}

/** The video engine is fetched on first use (keeps the app small and always current). */
function ensureTools() {
  if (fs.existsSync(ytdlpPath()) && (process.platform === 'linux' || fs.existsSync(ffmpegPath()))) {
    tools = { state: 'ready', message: '' }; return Promise.resolve();
  }
  if (toolsPromise) return toolsPromise;
  tools = { state: 'installing', message: 'Setting up the video engine (first time only)…' }; emit();
  toolsPromise = (async () => {
    const mac = process.platform === 'darwin';
    await downloadTo(`https://github.com/yt-dlp/yt-dlp/releases/latest/download/${mac ? 'yt-dlp_macos' : WIN ? 'yt-dlp.exe' : 'yt-dlp_linux'}`, ytdlpPath());
    await fsp.chmod(ytdlpPath(), 0o755);
    if (WIN) {
      const zip = path.join(binDir, 'ffmpeg.zip');
      await downloadTo('https://github.com/yt-dlp/FFmpeg-Builds/releases/latest/download/ffmpeg-master-latest-win64-gpl.zip', zip);
      // tar.exe ships with Windows 10 and 11 and reads zip files
      await run(path.join(process.env.SystemRoot || 'C:\\Windows', 'System32', 'tar.exe'), ['-xf', zip, '-C', binDir, '--strip-components=2', '*/bin/ffmpeg.exe', '*/bin/ffprobe.exe']);
      await fsp.rm(zip, { force: true });
      if (!fs.existsSync(ffmpegPath())) throw new Error('ffmpeg is missing');
    }
    if (mac) {
      for (const t of ['ffmpeg', 'ffprobe']) {
        const zip = path.join(binDir, t + '.zip');
        await downloadTo(`https://ffmpeg.martin-riedl.de/redirect/latest/macos/${process.arch === 'arm64' ? 'arm64' : 'amd64'}/release/${t}.zip`, zip);
        await run('/usr/bin/ditto', ['-x', '-k', zip, binDir]);
        await fsp.rm(zip, { force: true });
        await fsp.chmod(path.join(binDir, t), 0o755);
      }
      try { await run('/usr/bin/xattr', ['-cr', binDir]); } catch {}
    }
    tools = { state: 'ready', message: '' }; emit();
  })().catch(e => { tools = { state: 'error', message: 'Video engine could not be set up: ' + e.message }; toolsPromise = null; emit(); throw e; });
  return toolsPromise;
}
function toolStatus() { return tools; }

function ytdl(args, onLine, job) {
  return new Promise((resolve, reject) => {
    const full = ['--no-warnings', ...(fs.existsSync(ffmpegPath()) ? ['--ffmpeg-location', binDir] : []), ...(proxySocks ? ['--proxy', proxySocks] : []), ...args];
    const p = spawn(ytdlpPath(), full, { env: { ...process.env, PYTHONUNBUFFERED: '1' } });
    if (job) job.proc = p;
    let out = '', err = '', buf = '';
    p.stdout.on('data', d => {
      const s = d.toString(); out += s;
      if (onLine) { buf += s; let m; while ((m = /[\r\n]/.exec(buf))) { const l = buf.slice(0, m.index); buf = buf.slice(m.index + 1); if (l.trim()) onLine(l); } }
    });
    p.stderr.on('data', d => { err += d.toString(); });
    p.on('error', e => reject(new Error('The video engine could not start: ' + e.message)));
    p.on('close', code => code === 0 ? resolve(out) : reject(new Error(friendly(err))));
  });
}

function friendly(m) {
  if (!m) return "Couldn't read this link.";
  if (/Unsupported URL/i.test(m)) return 'No video or file found at this link.';
  if (/private|sign in|login/i.test(m)) return 'This video is private or needs a sign-in.';
  if (/DRM/.test(m)) return "This video is copy-protected (DRM) and can't be saved.";
  const l = m.split('\n').reverse().find(x => x.includes('ERROR'));
  return l ? l.replace(/.*ERROR:\s*/, '').slice(0, 160) : "Couldn't read this link.";
}

async function probe(raw) {
  const s = String(raw || '').trim();
  let u;
  try { u = new URL(s); } catch { return { kind: 'failed', message: "That doesn't look like a web link." }; }
  if (!/^https?:$/.test(u.protocol)) return { kind: 'failed', message: "That doesn't look like a web link." };
  try {
    const h = await head(s);
    if (FILE_EXT.test(u.pathname) || !h.isPage) return { kind: 'direct', url: s, head: h };
  } catch (e) { if (FILE_EXT.test(u.pathname) || /fetch failed|ENOTFOUND|ECONNREFUSED/i.test(String(e.message) + String(e.cause && e.cause.code))) return { kind: 'failed', message: "Couldn't reach this site. Check the link and your internet connection." }; }
  try { await ensureTools(); } catch (e) { return { kind: 'failed', message: tools.message }; }
  try {
    const out = await ytdl(['-J', '--flat-playlist', s]);
    const j = JSON.parse(out.slice(out.indexOf('{')));
    if (j._type === 'playlist') {
      const entries = (j.entries || []).map((e, i) => ({ title: e.title || `Video ${i + 1}`, url: e.url || e.webpage_url })).filter(e => e.url).slice(0, 1000);
      return { kind: 'playlist', url: s, title: j.title || 'Playlist', entries };
    }
    return videoInfo(s, j);
  } catch (e) { return { kind: 'failed', message: e.message }; }
}

function videoInfo(url, j) {
  let bestAudio = 0; const byH = {};
  for (const f of j.formats || []) {
    const size = f.filesize || f.filesize_approx || 0;
    const v = f.vcodec || 'none', a = f.acodec || 'none', h = f.height || 0;
    if (v === 'none' && a !== 'none') bestAudio = Math.max(bestAudio, size);
    if (v !== 'none' && h > 0) byH[h] = Math.max(byH[h] || 0, size);
  }
  const hs = Object.keys(byH).map(Number);
  const options = [];
  for (const s of [2160, 1440, 1080, 720, 480, 360]) {
    const m = hs.filter(h => h >= s * 0.8 && h <= s);
    if (!m.length) continue;
    options.push({ label: s === 2160 ? '4K · 2160p' : s === 1440 ? '2K · 1440p' : `${s}p`, format: `bv*[height<=${s}]+ba/b[height<=${s}]/b`, audioOnly: false, size: byH[Math.max(...m)] + bestAudio, height: s });
  }
  if (!options.length) options.push({ label: 'Best quality', format: 'bv*+ba/b', audioOnly: false, size: j.filesize_approx || 0, height: 0 });
  options.push({ label: 'Sound only · MP3', format: 'ba/b', audioOnly: true, size: bestAudio, height: -1 });
  const hasSubs = Object.keys(j.subtitles || {}).length > 0 || Object.keys(j.automatic_captions || {}).length > 0;
  return { kind: 'video', url, title: j.title || 'Video', thumb: j.thumbnail || null, duration: j.duration || 0, site: j.extractor_key || '', options, hasSubs };
}

const PROG = /\[download\]\s+([\d.]+)%\s+of\s+~?\s*([\d.]+)([KMG]i?B)(?:\s+at\s+([\d.]+)([KMG]i?B)\/s)?(?:\s+ETA\s+([\d:]+))?/;
function bytes(v, u) { const n = Number(v) || 0; return Math.round(n * ({ K: 1024, M: 1048576, G: 1073741824 }[u[0]] || 1)); }

async function ytdlDownload(id, job) {
  await ensureTools();
  const it = get(id);
  const dir = path.join(workRoot, id);
  fs.mkdirSync(dir, { recursive: true });
  const args = ['-o', path.join(dir, '%(title).90B.%(ext)s'), '--no-playlist', '--no-mtime', '--newline', '-N', String(Math.min(8, prefs.connections))];
  if (prefs.speedLimitMB > 0) args.push('-r', `${prefs.speedLimitMB}M`);
  if (it.audioOnly) args.push('-f', 'ba/b', '-x', '--audio-format', 'mp3', '--audio-quality', '0', '--embed-metadata');
  else {
    args.push('-f', it.format || 'bv*+ba/b', '--merge-output-format', 'mp4');
    if (it.subs) args.push('--write-subs', '--write-auto-subs', '--sub-langs', `${prefs.subsLang}.*`, '--embed-subs');
  }
  if (it.trimFrom && it.trimTo) args.push('--download-sections', `*${it.trimFrom}-${it.trimTo}`, '--force-keyframes-at-cuts');
  args.push(it.url);
  let lastT = 0;
  await ytdl(args, l => {
    if (/\[(Merger|ExtractAudio|FixupM3u8|EmbedSubtitle|Metadata)\]/.test(l)) { update(id, { error: 'Finishing…' }); return; }
    const m = PROG.exec(l); if (!m) return;
    if (Date.now() - lastT < 400) return; lastT = Date.now();
    const pct = Number(m[1]) / 100, total = bytes(m[2], m[3]);
    let eta = -1; if (m[6]) eta = m[6].split(':').reduce((a, b) => a * 60 + Number(b), 0);
    update(id, { progress: pct, total, done: Math.round(total * pct), speed: m[4] ? bytes(m[4], m[5]) : 0, eta, error: null });
  }, job);
  const files = fs.readdirSync(dir).filter(f => !/\.(part|ytdl|vtt|srt|json)$/i.test(f)).map(f => ({ f, s: fs.statSync(path.join(dir, f)).size }));
  if (!files.length) throw new Error('Nothing was downloaded');
  const best = files.sort((a, b) => b.s - a.s)[0];
  const dest = await finish(path.join(dir, best.f), best.f);
  fs.rmSync(dir, { recursive: true, force: true });
  update(id, { status: 'done', path: dest, fileName: path.basename(dest), progress: 1, done: best.s, total: best.s, speed: 0, eta: -1, error: null, finishedAt: Date.now() }, true);
  onDone(get(id));
}

async function resolveAuto(id) {
  const it = get(id);
  if (!it || !it.auto) return;
  let page = true;
  try { page = (await head(it.url)).isPage; } catch {}
  const h = prefs.quality;
  update(id, page ? { auto: false, site: true, format: h > 0 ? `bv*[height<=${h}]+ba/b[height<=${h}]/b` : 'bv*+ba/b', label: h > 0 ? `${h}p` : 'Best' } : { auto: false }, true);
}

// ---------- torrents ----------
let wt = null;
function torrentClient() {
  if (!wt) { const WebTorrent = require('webtorrent'); wt = new WebTorrent({ utp: false }); wt.on('error', () => {}); }
  return wt;
}
async function torrentDownload(id, job) {
  const it = get(id);
  const dir = path.join(workRoot, id);
  fs.mkdirSync(dir, { recursive: true });
  const src = it.url.startsWith('magnet:') ? it.url : fs.readFileSync(it.url);
  update(id, { error: 'Finding peers…' });
  const t = await new Promise((resolve, reject) => {
    let tick = null;
    const tor = torrentClient().add(src, { path: dir, destroyStoreOnDestroy: false }, t => {
      update(id, { title: t.name, total: t.length, label: `${t.files.length} file${t.files.length === 1 ? '' : 's'}` }, true);
    });
    job.torrent = tor;
    if (process.env.SASRI_TEST_PEER) tor.on('infoHash', () => tor.addPeer(process.env.SASRI_TEST_PEER));
    tick = setInterval(() => {
      if (!tor.ready) { update(id, { error: `Getting torrent details… ${tor.numPeers} peers` }); return; }
      update(id, { progress: tor.progress, done: Math.min(tor.downloaded, tor.length), total: tor.length, speed: Math.round(tor.downloadSpeed),
        eta: isFinite(tor.timeRemaining) ? Math.round(tor.timeRemaining / 1000) : -1, error: tor.numPeers ? `${tor.numPeers} peers` : 'Looking for peers…' });
    }, 1000);
    job.cleanup = () => clearInterval(tick);
    tor.on('done', () => { clearInterval(tick); resolve(tor); });
    tor.on('error', e => { clearInterval(tick); reject(e); });
  });
  const name = t.name, count = t.files.length, size = t.length;
  const first = t.files[0] && t.files[0].path;
  await new Promise(r => t.destroy({ destroyStore: false }, () => r()));
  job.torrent = null;
  let dest;
  if (count === 1 && first) dest = await finish(path.join(dir, first), path.basename(first));
  else {
    let target = path.join(folder(), name), n = 2;
    while (fs.existsSync(target)) target = path.join(folder(), `${name} (${n++})`);
    try { await fsp.rename(path.join(dir, name), target); } catch { await fsp.cp(path.join(dir, name), target, { recursive: true }); }
    dest = target;
  }
  fs.rmSync(dir, { recursive: true, force: true });
  update(id, { status: 'done', path: dest, fileName: count === 1 ? path.basename(dest) : `${name} (${count} files)`, progress: 1, done: size, total: size,
    speed: 0, eta: -1, error: null, finishedAt: Date.now() }, true);
  onDone(get(id));
}

function updateTools() {
  if (!fs.existsSync(ytdlpPath())) return;
  const p = spawn(ytdlpPath(), ['-U'], { stdio: 'ignore' }); p.on('error', () => {});
}

module.exports = { UA, FILE_EXT, cleanName, webStart, webProgress, webDone, webFail, onWebRetry, setProxy, init, getItems, getPrefs, setPrefs, add, pause, resume, remove, probe, setOnline, toolStatus, ensureTools, updateTools, folder, schedule, head, _test: { videoInfo, friendly } };
