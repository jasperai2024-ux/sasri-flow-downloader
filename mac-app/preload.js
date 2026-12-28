'use strict';
const { contextBridge, ipcRenderer } = require('electron');
const call = (ch) => (...a) => ipcRenderer.invoke(ch, ...a);
contextBridge.exposeInMainWorld('sasri', {
  items: call('items'), prefs: call('prefs'), setPrefs: call('set-prefs'), platform: process.platform, probe: call('probe'), webProbe: call('web-probe'), webDownload: call('web-download'), add: call('add'), duplicates: call('duplicates'), duplicateAnswer: call('web-duplicate-answer'),
  pause: call('pause'), resume: call('resume'), remove: call('remove'), openFile: call('open-file'), reveal: call('reveal'),
  openFolder: call('open-folder'), clipboard: call('clipboard'), copy: call('copy'), tools: call('tools'), disk: call('disk'),
  chooseFolder: call('choose-folder'), chooseTorrent: call('choose-torrent'), vpn: call('vpn'), vpnToggle: call('vpn-toggle'), version: call('version'),
  css: require('./adblock').CSS,
  on: (ch, f) => ipcRenderer.on(ch, (_e, d) => f(d)),
});
