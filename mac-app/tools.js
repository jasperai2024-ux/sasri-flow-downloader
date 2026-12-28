// Fetches the helper programs (yt-dlp, ffmpeg, Tor) and refuses any file that isn't exactly the published one.
//   yt-dlp       changes often: its checksum list must carry a valid signature from the yt-dlp release key below
//   ffmpeg, Tor  fixed versions: their SHA-256 is written here, so a changed file can never be used
'use strict';
const crypto = require('crypto');
const fs = require('fs');
const fsp = fs.promises;
const path = require('path');
const zlib = require('zlib');

const YTDLP = 'https://github.com/yt-dlp/yt-dlp/releases/latest/download/';
const FF = 'https://github.com/eugeneware/ffmpeg-static/releases/download/b6.1.1/';
const FFMPEG = {
  'darwin-arm64': { ffmpeg: '8923876afa8db5585022d7860ec7e589af192f441c56793971276d450ed3bbfa', ffprobe: 'd986a8ec7b030899fe66a8a288ed809a3543338705a3ce178cfb85869c5d80be' },
  'darwin-x64': { ffmpeg: '929b375c1182d956c51f7ac25e0b2b0411fb01f6f407aa15c9758efeb4242106', ffprobe: 'd4da574d6e2e197bd259b47d69cf262df9e312af24ad960444f6d806d3d4c186' },
  'win32-x64': { ffmpeg: '8883a3dffbd0a16cf4ef95206ea05283f78908dbfb118f73c83f4951dcc06d77', ffprobe: 'f309e6223ad89d2fe54bccd420a7709b66fd27540674e92309578ed491a43c8d' },
};
const TOR_VERSION = '16.0.4';
const TOR = {
  'darwin-arm64': ['macos-aarch64', 'cad68d130daeaa24a10a6dd3c42174f5c20cbc0a91e84a9e0a88422fafebf0c8'],
  'darwin-x64': ['macos-x86_64', 'ef8d2b4e251b4649816caccac4b1006c0b44aa1d61ee7f08f3e10bb7724a6fd0'],
  'win32-x64': ['windows-x86_64', 'a604c095282582fb7a466a47c945715f0ea148cbe8bbfe71a070970c702dbbd9'],
};
const platformKey = () => `${process.platform}-${process.platform === 'win32' ? 'x64' : process.arch}`;
const sha256 = b => crypto.createHash('sha256').update(b).digest('hex');

async function get(url) {
  const res = await fetch(url, { redirect: 'follow' });
  if (!res.ok) throw new Error(`${path.basename(url)} could not be downloaded (${res.status})`);
  return Buffer.from(await res.arrayBuffer());
}
function check(buf, expected, name) {
  if (sha256(buf) !== expected) throw new Error(`${name} failed its security check and was not installed`);
  return buf;
}
async function place(buf, dest) {
  await fsp.mkdir(path.dirname(dest), { recursive: true });
  await fsp.writeFile(dest + '.tmp', buf);
  await fsp.chmod(dest + '.tmp', 0o755);
  await fsp.rename(dest + '.tmp', dest);
}

// ---------- OpenPGP signature check (version 4, RSA) ----------
function packets(b) {
  const out = [];
  for (let i = 0; i < b.length;) {
    const h = b[i++]; let tag, len;
    if (h & 0x40) { // new format
      tag = h & 0x3f; const a = b[i++];
      if (a < 192) len = a; else if (a < 224) len = ((a - 192) << 8) + b[i++] + 192; else if (a === 255) { len = b.readUInt32BE(i); i += 4; } else throw new Error('Unsupported signature');
    } else {
      tag = (h >> 2) & 0x0f; const t = h & 3;
      if (t === 0) len = b[i++]; else if (t === 1) { len = b.readUInt16BE(i); i += 2; } else if (t === 2) { len = b.readUInt32BE(i); i += 4; } else throw new Error('Unsupported signature');
    }
    out.push({ tag, body: b.subarray(i, i + len) }); i += len;
  }
  return out;
}
const mpi = (b, o) => { const n = (b.readUInt16BE(o) + 7) >> 3; return [b.subarray(o + 2, o + 2 + n), o + 2 + n]; };
function publicKey(armored) {
  const b64 = armored.replace(/\r/g, '').split('\n\n')[1].split('\n').filter(l => l && !l.startsWith('=') && !l.startsWith('-')).join('');
  const k = packets(Buffer.from(b64, 'base64')).find(p => p.tag === 6).body;
  if (k[0] !== 4 || k[5] !== 1) throw new Error('Unsupported key');
  const [n, o] = mpi(k, 6), [e] = mpi(k, o);
  return crypto.createPublicKey({ key: { kty: 'RSA', n: n.toString('base64url'), e: e.toString('base64url') }, format: 'jwk' });
}
function verifySignature(data, sig, key) {
  const s = packets(sig).find(p => p.tag === 2);
  if (!s || s.body[0] !== 4 || s.body[1] !== 0 || s.body[2] !== 1) return false; // v4, binary document, RSA
  const hash = { 8: 'sha256', 9: 'sha384', 10: 'sha512' }[s.body[3]];
  if (!hash) return false;
  const b = s.body, hl = b.readUInt16BE(4), hashed = b.subarray(0, 6 + hl);
  let o = 6 + hl; o += 2 + b.readUInt16BE(o) + 2;
  const [m] = mpi(b, o), size = key.asymmetricKeyDetails.modulusLength / 8;
  const trailer = Buffer.alloc(6); trailer[0] = 4; trailer[1] = 0xff; trailer.writeUInt32BE(hashed.length, 2);
  return crypto.verify(hash, Buffer.concat([data, hashed, trailer]), key, Buffer.concat([Buffer.alloc(size - m.length), m]));
}

// ---------- installers ----------
const ytdlpAsset = () => process.platform === 'darwin' ? 'yt-dlp_macos' : process.platform === 'win32' ? 'yt-dlp.exe' : 'yt-dlp_linux';
/** Installs or updates yt-dlp. Does nothing when the installed copy is already the published one. */
async function installYtdlp(dest) {
  const [sums, sig] = await Promise.all([get(YTDLP + 'SHA2-256SUMS'), get(YTDLP + 'SHA2-256SUMS.sig')]);
  if (!verifySignature(sums, sig, publicKey(YTDLP_KEY))) throw new Error('The video engine failed its security check and was not installed');
  const line = sums.toString().split('\n').map(l => l.trim().split(/\s+/)).find(l => l[1] === ytdlpAsset());
  if (!line) throw new Error('The video engine is not available for this computer');
  if (fs.existsSync(dest) && sha256(await fsp.readFile(dest)) === line[0]) return false;
  await place(check(await get(YTDLP + ytdlpAsset()), line[0], 'The video engine'), dest);
  return true;
}
const ffmpegStamp = dir => path.join(dir, 'ffmpeg.version');
/** True when the installed ffmpeg is the one named in this file. Copies from older app versions are replaced. */
function ffmpegReady(dir) {
  const want = FFMPEG[platformKey()]; if (!want) return true; // Linux uses the system's own ffmpeg
  try { return fs.readFileSync(ffmpegStamp(dir), 'utf8') === want.ffmpeg; } catch { return false; }
}
async function installFfmpeg(dir) {
  const want = FFMPEG[platformKey()]; if (!want) return;
  const ext = process.platform === 'win32' ? '.exe' : '';
  for (const t of ['ffmpeg', 'ffprobe']) {
    const gz = check(await get(`${FF}${t}-${platformKey()}.gz`), want[t], t);
    await place(zlib.gunzipSync(gz), path.join(dir, t + ext));
  }
  await fsp.writeFile(ffmpegStamp(dir), want.ffmpeg);
}
/** Returns the checked Tor bundle (.tar.gz) for this computer. */
async function fetchTor() {
  const t = TOR[platformKey()]; if (!t) throw new Error('The VPN is not available for this computer');
  const file = `${TOR_VERSION}/tor-expert-bundle-${t[0]}-${TOR_VERSION}.tar.gz`;
  let buf;
  try { buf = await get('https://dist.torproject.org/torbrowser/' + file); }
  catch { buf = await get('https://archive.torproject.org/tor-package-archive/torbrowser/' + file); } // older versions move here
  return check(buf, t[1], 'The VPN engine');
}

const YTDLP_KEY = `-----BEGIN PGP PUBLIC KEY BLOCK-----

mQINBGP78C4BEAD0rF9zjGPAt0thlt5C1ebzccAVX7Nb1v+eqQjk+WEZdTETVCg3
WAM5ngArlHdm/fZqzUgO+pAYrB60GKeg7ffUDf+S0XFKEZdeRLYeAaqqKhSibVal
DjvOBOztu3W607HLETQAqA7wTPuIt2WqmpL60NIcyr27LxqmgdN3mNvZ2iLO+bP0
nKR/C+PgE9H4ytywDa12zMx6PmZCnVOOOu6XZEFmdUxxdQ9fFDqd9LcBKY2LDOcS
Yo1saY0YWiZWHtzVoZu1kOzjnS5Fjq/yBHJLImDH7pNxHm7s/PnaurpmQFtDFruk
t+2lhDnpKUmGr/I/3IHqH/X+9nPoS4uiqQ5HpblB8BK+4WfpaiEg75LnvuOPfZIP
KYyXa/0A7QojMwgOrD88ozT+VCkKkkJ+ijXZ7gHNjmcBaUdKK7fDIEOYI63Lyc6Q
WkGQTigFffSUXWHDCO9aXNhP3ejqFWgGMtCUsrbkcJkWuWY7q5ARy/05HbSM3K4D
U9eqtnxmiV1WQ8nXuI9JgJQRvh5PTkny5LtxqzcmqvWO9TjHBbrs14BPEO9fcXxK
L/CFBbzXDSvvAgArdqqlMoncQ/yicTlfL6qzJ8EKFiqW14QMTdAn6SuuZTodXCTi
InwoT7WjjuFPKKdvfH1GP4bnqdzTnzLxCSDIEtfyfPsIX+9GI7Jkk/zZjQARAQAB
tDdTaW1vbiBTYXdpY2tpICh5dC1kbHAgc2lnbmluZyBrZXkpIDxjb250YWN0QGdy
dWI0ay54eXo+iQJOBBMBCgA4FiEErAy75oSNaoc0ZK9OV89lkztadYEFAmP78C4C
GwMFCwkIBwIGFQoJCAsCBBYCAwECHgECF4AACgkQV89lkztadYEVqQ//cW7TxhXg
7Xbh2EZQzXml0egn6j8QaV9KzGragMiShrlvTO2zXfLXqyizrFP4AspgjSn/4NrI
8mluom+Yi+qr7DXT4BjQqIM9y3AjwZPdywe912Lxcw52NNoPZCm24I9T7ySc8lmR
FQvZC0w4H/VTNj/2lgJ1dwMflpwvNRiWa5YzcFGlCUeDIPskLx9++AJE+xwU3LYm
jQQsPBqpHHiTBEJzMLl+rfd9Fg4N+QNzpFkTDW3EPerLuvJniSBBwZthqxeAtw4M
UiAXh6JvCc2hJkKCoygRfM281MeolvmsGNyQm+axlB0vyldiPP6BnaRgZlx+l6MU
cPqgHblb7RW5j9lfr6OYL7SceBIHNv0CFrt1OnkGo/tVMwcs8LH3Ae4a7UJlIceL
V54aRxSsZU7w4iX+PB79BWkEsQzwKrUuJVOeL4UDwWajp75OFaUqbS/slDDVXvK5
OIeuth3mA/adjdvgjPxhRQjA3l69rRWIJDrqBSHldmRsnX6cvXTDy8wSXZgy51lP
m4IVLHnCy9m4SaGGoAsfTZS0cC9FgjUIyTyrq9M67wOMpUxnuB0aRZgJE1DsI23E
qdvcSNVlO+39xM/KPWUEh6b83wMn88QeW+DCVGWACQq5N3YdPnAJa50617fGbY6I
gXIoRHXkDqe23PZ/jURYCv0sjVtjPoVC+bg=
=bJkn
-----END PGP PUBLIC KEY BLOCK-----`;

module.exports = { installYtdlp, installFfmpeg, ffmpegReady, fetchTor, TOR_VERSION, _test: { sha256, check, publicKey, verifySignature, YTDLP_KEY } };
