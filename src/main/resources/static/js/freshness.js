// Small note in the bottom-right corner: when the offers were last searched and how many arrived in 24 h.
// Collapsed it is one short line; a click opens the details (works on phones too, where there is no hover).
import { api } from './api.js';
import { el, clear } from './dom.js';

const time = new Intl.DateTimeFormat('es-ES', { hour: '2-digit', minute: '2-digit' });
const day = new Intl.DateTimeFormat('es-ES', { day: 'numeric', month: 'short' });
const REFRESH_MS = 5 * 60 * 1000;

function sameDay(a, b) {
  return a.getFullYear() === b.getFullYear() && a.getMonth() === b.getMonth() && a.getDate() === b.getDate();
}

/** "hoy 08:01", "ayer 20:00", "mañana 08:00" or "14 dic 20:00". */
export function whenText(value, now = new Date()) {
  if (!value) return null;
  const d = new Date(value);
  const yesterday = new Date(now); yesterday.setDate(now.getDate() - 1);
  const tomorrow = new Date(now); tomorrow.setDate(now.getDate() + 1);
  const prefix = sameDay(d, now) ? 'hoy' : sameDay(d, yesterday) ? 'ayer' : sameDay(d, tomorrow) ? 'mañana' : day.format(d);
  return `${prefix} ${time.format(d)}`;
}

let open = false;

function render(box, data) {
  const last = whenText(data.lastSearchAt) ?? 'todavía no';
  const added = data.addedLast24h;
  const summary = el('button', {
    className: 'freshness-summary',
    attrs: { type: 'button', 'aria-expanded': String(open), title: 'Última actualización de las ofertas' },
    on: { click: () => { open = !open; render(box, data); } },
  }, `↻ ${last} · `, el('strong', { text: `+${added}` }), ' en 24 h');

  const details = open ? el('div', { className: 'freshness-details' },
    el('div', { text: `Última búsqueda: ${last}` }),
    el('div', { text: `Próxima: ${whenText(data.nextSearchAt) ?? 'búsqueda automática apagada'}` }),
    el('div', { text: `Ofertas nuevas en 24 h: ${added}` +
      (data.addedFromSheetLast24h ? ` (${data.addedFromSheetLast24h} de tu hoja)` : '') }),
  ) : null;

  clear(box).append(...[details, summary].filter(Boolean));
  box.hidden = false;
}

export async function refreshFreshness() {
  const box = document.getElementById('freshness');
  try {
    render(box, await api.freshness());
  } catch {
    box.hidden = true;
  }
}

/** Periodic refresh; the first load happens when main.js shows the first tab. */
export function startFreshness() {
  setInterval(refreshFreshness, REFRESH_MS);
}
