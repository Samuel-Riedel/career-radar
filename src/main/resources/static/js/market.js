// "Mercado": which jobs, tools and conditions are in demand, counted from the user's own stored offers.
import { api } from './api.js';
import { el, clear, format } from './dom.js';
import { label, JOB_GROUPS, PROFILES } from './labels.js';
import { barChart, tile, table, withTable, panel } from './charts.js';

const PERIODS = [['LAST_7_DAYS', '7 días'], ['LAST_30_DAYS', '30 días'], ['LAST_3_MONTHS', '3 meses'], ['ALL', 'Todo']];
const JOB_LABELS = Object.fromEntries(JOB_GROUPS.flatMap(([, groups]) => groups));
const NOT_STATED = 'NO_ESPECIFICADO';
const day = new Intl.DateTimeFormat('es-ES', { day: 'numeric', month: 'short', year: 'numeric' });

// Kept while the page is open, so coming back to the tab shows the same view.
const filters = { period: 'LAST_30_DAYS', category: '' };
let lastRequest = 0;

export async function renderMarket(root) {
  const results = el('div', { className: 'stack', attrs: { 'aria-live': 'polite' } });
  const periodButtons = PERIODS.map(([value, text]) => {
    const button = el('button', { className: 'btn', type: 'button', text, attrs: { 'aria-pressed': String(filters.period === value) } });
    button.addEventListener('click', () => {
      filters.period = value;
      periodButtons.forEach(b => b.setAttribute('aria-pressed', String(b === button)));
      load(results);
    });
    return button;
  });
  const category = el('select', {}, el('option', { value: '', text: 'Todas' }),
    PROFILES.map(p => el('option', { value: p, text: label(p) })));
  category.value = filters.category;
  category.addEventListener('change', () => { filters.category = category.value; load(results); });

  clear(root).append(
    el('h2', { text: 'Qué se pide ahora' }),
    el('div', { className: 'filters' },
      el('div', { className: 'row period', attrs: { role: 'group', 'aria-label': 'Periodo' } }, periodButtons),
      el('label', {}, 'Categoría', category)),
    results);
  await load(results);
}

async function load(results) {
  const request = ++lastRequest;
  try {
    const data = await api.market(filters.period, filters.category);
    if (request !== lastRequest) return; // another filter was chosen meanwhile
    clear(results).append(...content(data));
  } catch (e) {
    if (request !== lastRequest) return;
    clear(results).append(el('div', { className: 'panel empty', text: `No se pudo cargar el mercado: ${e.message}` }));
  }
}

function content(data) {
  if (!data.since) return [el('div', { className: 'panel empty', text: 'Aún no hay ofertas registradas: las cifras aparecerán aquí.' })];
  if (data.totalOffers === 0) {
    return [el('div', { className: 'panel empty', text: 'Ninguna oferta con estos filtros. Prueba con un periodo más largo u otra categoría.' }),
      weeksPanel(data.weeks), method(data)];
  }
  const total = data.totalOffers;
  const share = n => format.percent((n * 100) / total);
  const technologies = data.technologies.map(t => ({ key: t.name, n: t.n, muted: !t.inYourStack, note: t.inYourStack ? 'en tu perfil' : 'no está en tu perfil' }));
  return [
    el('div', { className: 'grid grid-tiles' },
      tile(format.number(total), 'Ofertas'),
      tile(share(data.junior), 'Dicen ser junior o sin experiencia'),
      tile(share(data.remoteSpain), '100 % remoto en España'),
      tile(share(data.withSalary), 'Publican el salario')),
    el('div', { className: 'market-panels' },
      ranking('Tipo de puesto', data.jobGroups, total,
        { labelFor: r => JOB_LABELS[r.key] ?? r.key, missing: data.otherJobs, missingText: 'Otros puestos', note: 'Según el título. Una oferta puede contar en varios.' }),
      ranking('Herramientas más pedidas', technologies, total,
        { labelFor: r => r.key, missing: data.noTechnology, missingText: 'No nombran ninguna conocida', note: 'En gris, las que no están en tu perfil.' }),
      filters.category ? null : ranking('Categoría', data.categories, total),
      ranking('Lugar de trabajo', data.places, total),
      ranking('Nivel', data.levels, total),
      ranking('Contrato', data.contracts, total),
      ranking('Idioma del anuncio', data.languages, total),
      ranking('Portales con más ofertas', data.portals, total)),
    weeksPanel(data.weeks),
    method(data),
  ];
}

/** Bars for what the ads do say, and one line under them for what they leave out. */
function ranking(title, rows, total, { labelFor = r => label(r.key), missing, missingText = 'No lo dicen', note } = {}) {
  const stated = rows.filter(r => r.key !== NOT_STATED);
  const left = missing ?? rows.find(r => r.key === NOT_STATED)?.n ?? 0;
  const chart = barChart(stated, { title, total, labelFor });
  return panel(title,
    stated.length ? withTable(chart, stated, [
      { title: 'Valor', value: labelFor },
      { title: 'Ofertas', value: r => format.number(r.n), num: true },
      { title: '% del total', value: r => format.percent((r.n * 100) / total), num: true },
    ]) : chart,
    left > 0 ? el('p', { className: 'small muted', text: `${missingText}: ${format.number(left)} (${format.percent((left * 100) / total)})` }) : null,
    note ? el('p', { className: 'small muted', text: note }) : null);
}

function weeksPanel(weeks) {
  const used = PROFILES.filter(p => weeks.some(w => w.categories.some(c => c.key === p)));
  return panel('Ofertas nuevas por semana', table(weeks, [
    { title: 'Semana del', value: w => day.format(localDate(w.monday)) },
    ...used.map(p => ({ title: label(p), value: w => format.number(w.categories.find(c => c.key === p)?.n ?? 0), num: true })),
    { title: 'Total', value: w => format.number(w.total), num: true },
  ], 'Últimas 12 semanas, sin aplicar los filtros de arriba. La primera fila es la semana en curso si ya han entrado ofertas.'));
}

/** "2026-12-28" as a local date (new Date(text) would read it as UTC). */
function localDate(text) {
  const [year, month, date] = text.split('-').map(Number);
  return new Date(year, month - 1, date);
}

function method(data) {
  return panel('Cómo se cuenta', el('p', { className: 'small muted',
    text: `Datos desde el ${day.format(new Date(data.since))}, por la fecha en que cada oferta entró en Career Radar. No es todo el mercado: son las ofertas que `
      + 'encuentran tus búsquedas y las que añades tú, así que lo que más buscas sale más. Cada oferta cuenta una vez, aunque luego la '
      + 'descartes o caduque; si está en dos portales, cuenta en los dos. Lo que un anuncio no dice se cuenta aparte y nunca se estima.' }));
}
