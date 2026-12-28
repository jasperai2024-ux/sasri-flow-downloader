// A small website with every kind of download link and pop-up trick, for the automatic tests.
'use strict';
const http = require('http');
const BIG = Buffer.alloc(6e6, 'sasri');
const page = port => `<!doctype html><title>Test page</title><meta name="viewport" content="width=device-width"><style>body{font:16px sans-serif}a,button{display:block;margin:12px 6px;width:260px;height:36px}</style>
<a id="plain" href="/file.zip">zip</a>
<a id="auth" href="/private/report.pdf">members only</a>
<a id="blank" target="_blank" href="/other.zip">new window</a>
<form method="post" action="/export"><button id="post">export</button></form>
<a id="blob" download="notes.txt">made by the page</a>
<a id="data" download="d.csv" href="data:text/csv,a%2Cb">data link</a>
<a id="slow" href="/slow.bin">slow</a>
<a id="article" target="_blank" href="http://localhost:${port}/article">a real link</a>
<button id="ad">play</button>
<a id="combo" href="/page2">link with an ad behind it</a>
<button id="under">play 2</button>
<button id="cdn">download from another site</button>
<button id="program">free player</button>
<button id="trap">show trap</button>
<script>
const other = 'http://localhost:${port}';
blob.onclick = () => { blob.href = URL.createObjectURL(new Blob(['hello blob'])); setTimeout(() => URL.revokeObjectURL(blob.href), 0); };
ad.onclick = () => window.open(other + '/ad');
combo.onclick = () => window.open(other + '/ad');
under.onclick = () => { window.open('/page2'); location.href = other + '/ad'; };
cdn.onclick = () => window.open(other + '/get?id=5');
program.onclick = () => window.open(other + '/player');
trap.onclick = () => { const a = document.createElement('a'); a.id = 'overlay'; a.href = other + '/ad'; a.target = '_blank'; a.style.cssText = 'position:fixed;inset:0;margin:0;width:100vw;height:100vh;opacity:.01'; document.body.append(a); };
</script>`;
function start(port = 0) {
  const srv = http.createServer((q, r) => {
    const u = new URL(q.url, 'http://x'), p = u.pathname, me = srv.address().port;
    const send = (b, h = {}, s = 200) => { b = Buffer.from(b); r.writeHead(s, { 'content-length': b.length, ...h }); r.end(q.method === 'HEAD' ? undefined : b); };
    const html = t => send(`<!doctype html><title>${t}</title>${t}`, { 'content-type': 'text/html' });
    if (p === '/') return send(page(me), { 'content-type': 'text/html', 'set-cookie': 'sid=ok; HttpOnly' });
    if (p === '/file.zip' || p === '/other.zip') {
      const body = p === '/file.zip' ? BIG : BIG.subarray(0, 3e6), m = /bytes=(\d+)-(\d*)/.exec(q.headers.range || '');
      if (!m) return send(body, { 'content-type': 'application/zip' });
      const a = +m[1], b = m[2] ? +m[2] : body.length - 1;
      return send(body.subarray(a, b + 1), { 'content-type': 'application/zip', 'content-range': `bytes ${a}-${b}/${body.length}` }, 206);
    }
    if (p === '/private/report.pdf') return /sid=ok/.test(q.headers.cookie || '') ? send('%PDF-private', { 'content-type': 'application/pdf', 'content-disposition': 'attachment; filename="report.pdf"' }) : html('login');
    if (p === '/export') return q.method === 'POST' ? send('a,b\n1,2', { 'content-type': 'text/csv', 'content-disposition': 'attachment; filename="export.csv"' }) : send('no', {}, 405);
    if (p === '/get') return send('photo pack', { 'content-type': 'application/zip', 'content-disposition': 'attachment; filename="photos.zip"' });
    if (p === '/player') return send('MZ', { 'content-type': 'application/octet-stream', 'content-disposition': 'attachment; filename="player.exe"' });
    if (p === '/slow.bin') {
      r.writeHead(200, { 'content-type': 'application/octet-stream', 'content-length': BIG.length }); let i = 0;
      const t = setInterval(() => { if (i >= BIG.length || r.destroyed) { clearInterval(t); return r.end(); } r.write(BIG.subarray(i, i += 300000)); }, 100); return;
    }
    if (p === '/article' || p === '/page2' || p === '/ad') return html(p.slice(1));
    send('not found', {}, 404);
  });
  return new Promise(res => srv.listen(port, () => res(srv)));
}
module.exports = { start };
if (require.main === module) start(8123).then(() => console.log('http://127.0.0.1:8123'));
