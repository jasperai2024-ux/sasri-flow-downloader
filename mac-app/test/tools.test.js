// Checks the security checks: node test/tools.test.js [--install]
'use strict';
const assert = require('assert'), fs = require('fs'), os = require('os'), path = require('path');
const { execFileSync } = require('child_process');
const tools = require('../tools'), { check, sha256, publicKey, verifySignature, YTDLP_KEY } = tools._test;
(async () => {
  const f = n => fs.readFileSync(path.join(__dirname, 'fixtures', n)), sums = f('SHA2-256SUMS'), sig = f('SHA2-256SUMS.sig'), key = publicKey(YTDLP_KEY);
  assert.equal(verifySignature(sums, sig, key), true); console.log('  ok    genuine yt-dlp list accepted');
  const bad = Buffer.from(sums); bad[5] ^= 1; assert.equal(verifySignature(bad, sig, key), false); console.log('  ok    changed yt-dlp list refused');
  const other = require('crypto').generateKeyPairSync('rsa', { modulusLength: 4096 }).publicKey; assert.equal(verifySignature(sums, sig, other), false); console.log('  ok    other signer refused');
  assert.throws(() => check(Buffer.from('changed'), sha256('original'), 'ffmpeg'), /security check/); console.log('  ok    changed file refused');
  if (!process.argv.includes('--install')) return;
  const d = fs.mkdtempSync(path.join(os.tmpdir(), 'sasri-tools-')), x = process.platform === 'win32' ? '.exe' : '';
  await tools.installYtdlp(path.join(d, 'yt-dlp' + x)); console.log('  ok    yt-dlp ' + execFileSync(path.join(d, 'yt-dlp' + x), ['--version']).toString().trim() + ' installed and runs');
  if (process.platform !== 'linux') {
    await tools.installFfmpeg(d); assert(tools.ffmpegReady(d)); console.log('  ok    ' + execFileSync(path.join(d, 'ffmpeg' + x), ['-version']).toString().split('\n')[0]);
    console.log('  ok    ' + execFileSync(path.join(d, 'ffprobe' + x), ['-version']).toString().split('\n')[0]);
    fs.writeFileSync(path.join(d, 'tor.tgz'), await tools.fetchTor()); execFileSync(process.platform === 'win32' ? 'C:\\Windows\\System32\\tar.exe' : '/usr/bin/tar', ['-xzf', path.join(d, 'tor.tgz'), '-C', d]);
    console.log('  ok    ' + execFileSync(path.join(d, 'tor', 'tor' + x), ['--version'], { env: { ...process.env, DYLD_LIBRARY_PATH: path.join(d, 'tor') } }).toString().split('\n')[0]);
  }
})().catch(e => { console.error('  FAIL  ' + e.message); process.exit(1); });
