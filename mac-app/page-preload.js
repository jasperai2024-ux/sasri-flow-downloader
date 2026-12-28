// Runs in every page of the built-in browser, out of the page's reach.
// Tells the app what the person really clicked, so it can tell a link from a pop-up ad.
'use strict';
const { ipcRenderer } = require('electron');
function real(el) { // an invisible or page-sized link is a trap laid over the page, not something a person chose
  const r = el.getBoundingClientRect(), s = getComputedStyle(el);
  if (r.width * r.height > innerWidth * innerHeight * 0.5) return false;
  if (s.visibility === 'hidden' || Number(s.opacity) < 0.1) return false;
  return !!(el.innerText.trim() || el.querySelector('img,svg,picture,video,canvas') || el.getAttribute('aria-label') || s.backgroundImage !== 'none');
}
const tell = (href, form) => ipcRenderer.sendSync('page-click', { href, form: !!form });
const onClick = e => {
  if (!e.isTrusted) return; // clicks made by the page's own scripts don't count
  const a = e.composedPath().find(n => n.tagName === 'A' && n.href);
  tell(a && real(a) ? String(a.href) : null);
};
addEventListener('click', onClick, true);
addEventListener('auxclick', onClick, true);
addEventListener('submit', e => { if (e.isTrusted && e.target.action) tell(String(e.target.action), true); }, true);
