// Tab navigation and the CV warning in the header.
import { api } from './api.js';
import { renderQueue } from './queue.js';
import { renderAnalytics, renderRadar, renderFunnel, invalidateAnalytics } from './analytics.js';
import { renderAccounts } from './accounts.js';
import { renderSearch } from './search.js';
import { renderSheet } from './sheet.js';
import { renderSettings, renderUpcoming } from './settings.js';
import { startFreshness, refreshFreshness } from './freshness.js';

const renderers = {
  queue: renderQueue,
  analytics: renderAnalytics,
  radar: renderRadar,
  funnel: renderFunnel,
  search: renderSearch,
  sheet: renderSheet,
  accounts: renderAccounts,
  settings: root => renderSettings(root, () => { invalidateAnalytics(); refreshCvWarning(); }),
  upcoming: renderUpcoming,
};

function show(tab) {
  for (const button of document.querySelectorAll('.tabs button')) {
    const active = button.dataset.tab === tab;
    button.setAttribute('aria-selected', String(active));
    document.getElementById(`tab-${button.dataset.tab}`).hidden = !active;
  }
  if (tab === 'queue' || tab === 'analytics' || tab === 'radar' || tab === 'funnel') invalidateAnalytics();
  renderers[tab](document.getElementById(`tab-${tab}`));
  refreshFreshness();
  history.replaceState(null, '', `#${tab}`);
}

async function refreshCvWarning() {
  const box = document.getElementById('cv-warning');
  try {
    const [cvs, categories] = await Promise.all([api.cvs(), api.categories()]);
    const active = new Set(categories.filter(c => c.activa).map(c => c.codigo));
    const missing = cvs.filter(c => !c.available && active.has(c.profile)).map(c => c.file);
    box.hidden = missing.length === 0;
    box.textContent = missing.length ? `⚠ Faltan CVs de categorías activas: ${missing.join(', ')}` : '';
  } catch {
    box.hidden = true;
  }
}

for (const button of document.querySelectorAll('.tabs button')) {
  button.addEventListener('click', () => show(button.dataset.tab));
}
const initial = location.hash.slice(1);
show(renderers[initial] ? initial : 'queue');
refreshCvWarning();
startFreshness();
