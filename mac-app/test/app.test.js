// Opens the real app, clicks with a real mouse in the built-in browser, and checks what lands on disk.
//   npm test
'use strict';
const { app, BrowserWindow, webContents } = require('electron');
const fs = require('fs'), os = require('os'), path = require('path');
const ud = fs.mkdtempSync(path.join(os.tmpdir(), 'sasri-test-')), saved = path.join(ud, 'saved');
app.setPath('userData', ud);
fs.writeFileSync(path.join(ud, 'prefs.json'), JSON.stringify({ folder: saved, autoPaste: false }));
app.commandLine.appendSwitch('no-proxy-server');
require('../main.js');

const wait = ms => new Promise(r => setTimeout(r, ms));
async function until(f, what, ms = 15000) { const end = Date.now() + ms; let v; while (Date.now() < end) { try { v = await f(); } catch {} if (v) return v; await wait(100); } throw new Error('Timed out: ' + what); }
let failed = 0, passed = 0;
async function test(name, f) { try { await f(); passed++; console.log('  ok    ' + name); } catch (e) { failed++; console.log('  FAIL  ' + name + '\n        ' + e.message); } }
const equal = (a, b, m) => { if (JSON.stringify(a) !== JSON.stringify(b)) throw new Error(`${m || ''} expected ${JSON.stringify(b)}, got ${JSON.stringify(a)}`); };

app.whenReady().then(async () => {
  const srv = await require('./server').start(), home = `http://127.0.0.1:${srv.address().port}/`;
  const win = await until(() => BrowserWindow.getAllWindows()[0], 'the window');
  const ui = js => win.webContents.executeJavaScript(js);
  await until(() => ui('typeof Tabs === "object" && !!document.querySelector(".hero h1")'), 'the interface');
  const guest = () => webContents.getAllWebContents().find(x => x.getType() === 'webview');
  const tabs = () => ui('Tabs.list.length'), url = () => guest().getURL(), blocked = () => ui('Tabs.get().blocked');
  const items = () => ui('sasri.items()'), size = n => fs.statSync(path.join(saved, n)).size;
  async function open() { await ui(`go('browser'); Tabs.open(Tabs.get(), ${JSON.stringify(home)}); 0`); await until(async () => url() === home && !guest().isLoading() && await guest().executeJavaScript('document.readyState==="complete" && !!window.plain'), 'the test page'); await guest().executeJavaScript('new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(()=>setTimeout(r,300))))'); /* drawn, so clicks can land */ }
  async function click(id) {
    const g = guest(), p = await g.executeJavaScript(`(()=>{const e=document.getElementById('${id}');e.scrollIntoView({block:'center'});const r=e.getBoundingClientRect();return {x:Math.round(r.x+r.width/2),y:Math.round(r.y+r.height/2)}})()`);
    for (const type of ['mouseMove', 'mouseDown', 'mouseUp']) g.sendInputEvent({ type, ...p, button: 'left', clickCount: 1 });
  }
  const has = (n, s) => until(() => fs.existsSync(path.join(saved, n)) && size(n) === s, n + ' to be saved');

  console.log(`SaSri Flow on ${process.platform} ${process.arch}, Electron ${process.versions.electron}`);
  console.log('Downloads'); await open();
  await test('ordinary file link', async () => { await click('plain'); await has('file.zip', 6e6); });
  await test('file behind a sign-in', async () => { await click('auth'); await has('report.pdf', 12); });
  await test('link that opens a new window', async () => { await click('blank'); await has('other.zip', 3e6); equal(await tabs(), 1, 'tabs'); });
  await test('export button that submits a form', async () => { await click('post'); await has('export.csv', 7); });
  await test('file the page creates itself', async () => { await click('blob'); await has('notes.txt', 10); });
  await test('file embedded in the page', async () => { await click('data'); await has('d.csv', 3); });
  await test('download button that uses another site', async () => { await click('cdn'); await has('photos.zip', 10); equal(await tabs(), 1, 'tabs'); });
  await test('pause, resume and finish', async () => {
    await click('slow'); const it = await until(async () => (await items()).find(i => i.fileName === 'slow.bin' && i.progress > 0.05), 'slow.bin to start');
    await ui(`sasri.pause('${it.id}')`); await wait(500); const a = (await items()).find(i => i.id === it.id); await wait(800); const b = (await items()).find(i => i.id === it.id);
    equal([a.status, b.done], ['paused', a.done]); await ui(`sasri.resume('${it.id}')`); await has('slow.bin', 6e6);
  });

  console.log('Duplicates');
  const sheet = () => ui('!document.querySelector("#sheet").classList.contains("hidden") && document.querySelector("#sheetPanel h2").textContent');
  await test('a file you already have: asks, and "no" keeps one copy', async () => {
    const n = (await items()).length; await click('plain'); equal(await until(sheet, 'the question'), 'You already have this file');
    await ui('closeSheet()'); await wait(600); equal([(await items()).length, fs.existsSync(path.join(saved, 'file (2).zip'))], [n, false]);
  });
  await test('"Download again" saves a second copy', async () => { await click('plain'); await until(sheet, 'the question'); await ui('document.querySelector("#dupAgain").click()'); await has('file (2).zip', 6e6); });
  await test('several links: only the new ones', async () => {
    await ui(`addDownloads([{url:'${home}file.zip',title:'a',auto:true},{url:'${home}new.zip',title:'b',auto:true}])`); equal(await until(sheet, 'the question'), '1 of 2 are already here'); await ui('closeSheet()');
  });
  await test('deleted from the folder: no longer a duplicate', async () => { fs.unlinkSync(path.join(saved, 'd.csv')); await click('data'); await has('d.csv', 3); });

  console.log('Pop-ups');
  await test('pop-up ad: nothing opens', async () => { await open(); await click('ad'); await until(async () => await blocked() > 0, 'the block'); equal([await tabs(), url()], [1, home]); });
  await test('link with an ad behind it: only the link opens', async () => { await open(); await click('combo'); await until(() => /page2$/.test(url()), 'page2'); await wait(500); equal(await tabs(), 1, 'tabs'); });
  await test('ad that takes over the tab: stopped', async () => { await open(); await click('under'); await wait(1500); equal([await tabs(), url()], [1, home]); });
  await test('invisible ad over the whole page: stopped', async () => { await open(); await click('trap'); await until(() => guest().executeJavaScript('!!window.overlay'), 'the trap'); await click('overlay'); await until(async () => await blocked() > 0, 'the block'); equal([await tabs(), url()], [1, home]); });
  await test('pop-up that sends a program: refused', async () => { await open(); await click('program'); await until(async () => await blocked() > 0, 'the block'); await wait(500); equal((await items()).some(i => /player/.test(i.fileName)), false); });
  await test('a real link to another site opens in the same tab', async () => { await open(); await click('article'); await until(() => /localhost.*article$/.test(url()), 'the article'); equal(await tabs(), 1, 'tabs'); });

  if (process.env.SASRI_SHOTS) {
    fs.mkdirSync(process.env.SASRI_SHOTS, { recursive: true }); await ui('closeSheet()');
    for (const p of ['home', 'browser', 'library', 'vpn', 'settings']) { await ui(`go('${p}')`); for (let k = 0; k < 3; k++) { await wait(500); await win.webContents.capturePage(); } fs.writeFileSync(path.join(process.env.SASRI_SHOTS, `${process.platform}-${p}.png`), (await win.webContents.capturePage()).toPNG()); }
  }
  console.log(`${passed} passed, ${failed} failed`);
  srv.close(); app.exit(failed ? 1 : 0);
}).catch(e => { console.error(e); app.exit(1); });
setTimeout(() => { console.error('The tests took too long'); app.exit(1); }, 240000);
