// Builds the installers' app folders:  node pack.js darwin arm64 | darwin x64 | win32 x64   ->  out/
'use strict';
const { packager } = require('@electron/packager');
const { execSync } = require('child_process');
const fs = require('fs'), path = require('path');
const [platform, arch] = process.argv.slice(2), root = __dirname, pkg = require('./package.json');
const name = `SaSri Flow ${pkg.version}`, stage = path.join(root, 'stage');
fs.rmSync(stage, { recursive: true, force: true }); fs.mkdirSync(stage);
for (const f of ['main.js', 'engine.js', 'tools.js', 'adblock.js', 'preload.js', 'page-preload.js', 'ui', 'package-lock.json']) fs.cpSync(path.join(root, f), path.join(stage, f), { recursive: true });
// Installs next to SaSri Flow Downloader 2.1.0, and keeps using the lists and settings of 2.0.2.
fs.writeFileSync(path.join(stage, 'package.json'), JSON.stringify({ ...pkg, name: 'sasri-flow-202', productName: name, dataFolder: 'SaSri Flow 2.0.2' }, null, 2));
execSync('npm ci --omit=dev --omit=optional --no-audit --no-fund', { cwd: stage, stdio: 'inherit' });
packager({
  dir: stage, name, platform, arch, out: path.join(root, 'out'), overwrite: true, prune: false, asar: true, electronVersion: pkg.devDependencies.electron,
  appVersion: pkg.version, buildVersion: pkg.version.replace(/\./g, ''), appCopyright: '© 2026 SaSri', icon: path.join(root, platform === 'darwin' ? 'icon.icns' : 'icon.ico'),
  ...(platform === 'darwin' ? { appBundleId: 'com.sasri.flowdownloader.v202', extendInfo: path.join(root, 'extend-info.plist'), protocols: [{ name: 'Magnet link', schemes: ['magnet'] }] }
    : { win32metadata: { CompanyName: 'SaSri', ProductName: name, FileDescription: name } }),
}).then(d => console.log(d[0])).catch(e => { console.error(e); process.exit(1); });
