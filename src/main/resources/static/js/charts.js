// Minimal accessible charts built from HTML: horizontal bars (one series), a two-part split bar,
// stat tiles and a table view. Hover/focus shows a tooltip; values are also printed at the bar end.
import { el, format } from './dom.js';
import { label } from './labels.js';

/**
 * Horizontal bar chart. rows: [{ key, n, muted?, note? }].
 * colorFor(row, index) may return a CSS color (used for the ordinal funnel ramp).
 */
export function barChart(rows, { title, valueFormat = format.number, total, colorFor, labelFor = r => label(r.key) } = {}) {
  if (!rows || rows.length === 0) return el('p', { className: 'muted small', text: 'Sin datos todavía.' });
  const max = Math.max(...rows.map(r => Number(r.n)), 1);
  const grid = el('div', { className: 'bars', attrs: { role: 'list', 'aria-label': title } });
  rows.forEach((row, i) => {
    const value = Number(row.n);
    const share = total ? ` (${format.percent((value * 100) / total)})` : '';
    const bar = el('div', { className: `bar${row.muted ? ' muted-bar' : ''}` });
    bar.style.width = `${Math.max((value / max) * 100, value > 0 ? 1.5 : 0)}%`;
    const color = colorFor?.(row, i);
    if (color) bar.style.background = color;
    grid.append(
      el('div', { className: 'bar-label', text: labelFor(row) }),
      el('div', { className: 'bar-track', attrs: { role: 'listitem', tabindex: 0, 'aria-label': `${labelFor(row)}: ${valueFormat(value)}${share}` } },
        bar,
        el('span', { className: 'bar-value', text: valueFormat(value) + share }),
        el('span', { className: 'tooltip', text: `${labelFor(row)}: ${valueFormat(value)}${share}${row.note ? ` · ${row.note}` : ''}` })));
  });
  return grid;
}

/** Two-part 100 % bar with legend and direct labels (e.g. salary published vs hidden). */
export function splitBar(parts) {
  const total = parts.reduce((s, p) => s + Number(p.n), 0);
  if (total === 0) return el('p', { className: 'muted small', text: 'Sin datos todavía.' });
  const bar = el('div', { className: 'split', attrs: { role: 'img', 'aria-label': parts.map(p => `${p.label}: ${p.n}`).join(', ') } });
  for (const p of parts) {
    if (Number(p.n) === 0) continue;
    const seg = el('div', { attrs: { title: `${p.label}: ${p.n} (${format.percent((p.n * 100) / total)})` } });
    seg.style.flex = String(p.n);
    seg.style.background = p.color;
    bar.append(seg);
  }
  const legend = el('div', { className: 'legend' },
    parts.map(p => el('span', {}, el('i', { attrs: { 'aria-hidden': 'true' } }), `${p.label}: ${p.n} (${format.percent((p.n * 100) / total)})`)));
  [...legend.querySelectorAll('i')].forEach((swatch, i) => { swatch.style.background = parts[i].color; });
  return el('div', {}, bar, legend);
}

export function tile(value, text) {
  return el('div', { className: 'tile' }, el('div', { className: 'value', text: value }), el('div', { className: 'label', text }));
}

/** Data table; columns: [{ title, value: row => text, num? }]. */
export function table(rows, columns, caption) {
  if (!rows || rows.length === 0) return el('p', { className: 'muted small', text: 'Sin datos todavía.' });
  return el('div', { className: 'table-wrap' },
    el('table', {},
      caption ? el('caption', { className: 'muted small', text: caption, attrs: { style: 'text-align:left' } }) : null,
      el('thead', {}, el('tr', {}, columns.map(c => el('th', { className: c.num ? 'num' : '', text: c.title, attrs: { scope: 'col' } })))),
      el('tbody', {}, rows.map(r => el('tr', {}, columns.map(c => el('td', { className: c.num ? 'num' : '', text: c.value(r) })))))));
}

/** Chart + a collapsible table with the same numbers (accessibility / exact values). */
export function withTable(chart, rows, columns) {
  return el('div', {}, chart, el('details', {}, el('summary', { className: 'small', text: 'Ver como tabla' }), table(rows, columns)));
}

export function panel(title, ...content) {
  return el('section', { className: 'panel' }, el('h3', { text: title }), ...content);
}
