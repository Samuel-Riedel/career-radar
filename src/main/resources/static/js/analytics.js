// Analytics (salaries, contracts, hours), junior radar (levels, call probability, technologies)
// and the conversion funnel with advance/hire rates per company and per category.
import { api } from './api.js';
import { el, clear, format } from './dom.js';
import { label } from './labels.js';
import { barChart, splitBar, tile, table, withTable, panel } from './charts.js';

let cache = null;

async function load(force = false) {
  if (!cache || force) cache = await api.analytics();
  return cache;
}

export function invalidateAnalytics() {
  cache = null;
}

async function render(root, build) {
  clear(root).append(el('p', { className: 'muted', text: 'Cargando…' }));
  try {
    const data = await load();
    clear(root);
    if (data.totalOffers === 0) {
      root.append(el('div', { className: 'panel empty', text: 'Aún no hay ofertas registradas: las cifras aparecerán aquí.' }));
      return;
    }
    root.append(build(data));
  } catch (e) {
    clear(root).append(el('div', { className: 'panel empty', text: `No se pudo cargar la analítica: ${e.message}` }));
  }
}

const countColumns = [
  { title: 'Valor', value: r => label(r.key) },
  { title: 'Ofertas', value: r => format.number(r.n), num: true },
];

// ---------------------------------------------------------------- analytics

export function renderAnalytics(root) {
  return render(root, data => {
    const s = data.salaries;
    const knownTotal = s.published + s.hidden;
    return el('div', { className: 'stack' },
      el('h2', { text: 'Salarios' }),
      el('div', { className: 'grid grid-tiles' },
        tile(format.percent(knownTotal ? (s.published * 100) / knownTotal : 0), 'Ofertas que publican salario'),
        tile(s.avgMin == null ? '—' : `${format.money(s.avgMin)} – ${format.money(s.avgMax)}`, 'Media publicada (mín. – máx.)'),
        tile(s.lowest == null ? '—' : `${format.money(s.lowest)} – ${format.money(s.highest)}`, 'Rango publicado (más bajo – más alto)'),
        tile(format.number(s.monthly), 'Salarios mensuales anualizados ×12')),
      el('div', { className: 'grid grid-2' },
        panel('Salario visible vs oculto',
          splitBar([
            { label: 'Publicado', n: s.published, color: 'var(--series-1)' },
            { label: 'Oculto', n: s.hidden, color: 'var(--series-2)' },
          ]),
          el('p', { className: 'small muted', text: 'Solo se cuentan cifras que la oferta publica; nunca se estima un salario.' })),
        panel('Reparto por tramos (punto medio, bruto anual)',
          withTable(barChart(s.ranges, { title: 'Tramos de salario', total: s.published }), s.ranges, countColumns))),
      panel('Salario por categoría', table(s.byProfile, [
        { title: 'Categoría', value: r => label(r.profile) },
        { title: 'Ofertas', value: r => format.number(r.offers), num: true },
        { title: 'Con salario', value: r => format.number(r.published), num: true },
        { title: 'Media mín.', value: r => format.money(r.avgMin), num: true },
        { title: 'Media máx.', value: r => format.money(r.avgMax), num: true },
      ])),
      el('h2', { text: 'Contratos y jornada', attrs: { style: 'margin-top:.5rem' } }),
      el('div', { className: 'grid grid-2' },
        panel('Tipo de contrato', withTable(barChart(data.contracts, { title: 'Tipo de contrato', total: data.totalOffers }), data.contracts, countColumns)),
        panel('Jornada', withTable(barChart(data.workdays, { title: 'Jornada', total: data.totalOffers }), data.workdays, countColumns)),
        panel('Horas semanales', withTable(barChart(data.weeklyHours, { title: 'Horas semanales', total: data.totalOffers }), data.weeklyHours, countColumns))));
  });
}

// ------------------------------------------------------------------- radar

export function renderRadar(root) {
  return render(root, data => {
    const juniorish = data.levels.filter(l => l.key === 'JUNIOR' || l.key === 'ENTRY_LEVEL').reduce((a, l) => a + l.n, 0);
    const high = data.callProbability.find(p => p.key === 'ALTA')?.n ?? 0;
    const techRows = data.technologies.map(t => ({ key: t.name, n: t.n, muted: !t.inYourStack, note: t.inYourStack ? 'en tu stack' : 'no está en tu stack' }));
    return el('div', { className: 'stack' },
      el('div', { className: 'grid grid-tiles' },
        tile(format.number(data.totalOffers), 'Ofertas registradas'),
        tile(format.percent((juniorish * 100) / data.totalOffers), 'Junior o sin experiencia'),
        tile(format.number(high), 'Con probabilidad de llamada alta')),
      el('div', { className: 'grid grid-2' },
        panel('Nivel pedido', withTable(barChart(data.levels, { title: 'Nivel pedido', total: data.totalOffers }), data.levels, countColumns)),
        panel('Probabilidad de llamada',
          withTable(barChart(data.callProbability, { title: 'Probabilidad de llamada', total: data.totalOffers }), data.callProbability, countColumns),
          el('p', { className: 'small muted', text: 'Estimación según la puntuación: alta ≥ 80, media 60–79, baja < 60.' }))),
      panel('Tecnologías más pedidas',
        el('div', { className: 'legend', attrs: { style: 'margin-bottom:.5rem' } },
          el('span', {}, swatch('var(--series-1)'), 'En tu stack'),
          el('span', {}, swatch('var(--muted-bar)'), 'No está en tu stack')),
        withTable(barChart(techRows, { title: 'Tecnologías más pedidas', labelFor: r => r.key }), techRows, [
          { title: 'Tecnología', value: r => r.key },
          { title: 'Ofertas', value: r => format.number(r.n), num: true },
          { title: 'En tu stack', value: r => (r.muted ? 'No' : 'Sí') },
        ])));
  });
}

function swatch(color) {
  const i = el('i', { attrs: { 'aria-hidden': 'true' } });
  i.style.background = color;
  return i;
}

// ------------------------------------------------------------------ funnel

const RAMP = ['var(--ramp-1)', 'var(--ramp-2)', 'var(--ramp-3)', 'var(--ramp-4)', 'var(--ramp-5)'];

export function renderFunnel(root) {
  return render(root, data => {
    const rateColumns = first => [
      { title: first, value: r => (first === 'Categoría' ? label(r.key) : r.key) },
      { title: 'Aplicadas', value: r => format.number(r.applied), num: true },
      { title: 'Avanzan (prueba/entrevista)', value: r => format.number(r.advanced), num: true },
      { title: 'Ofertas', value: r => format.number(r.offers), num: true },
      { title: 'Contratado', value: r => format.number(r.hired), num: true },
      { title: 'Tasa de avance', value: r => format.percent(r.advanceRate), num: true },
      { title: 'Tasa de contratación', value: r => format.percent(r.hireRate), num: true },
    ];
    return el('div', { className: 'stack' },
      panel('Embudo de conversión',
        withTable(barChart(data.funnel, { title: 'Embudo de conversión', total: data.funnel[0]?.n, colorFor: (_, i) => RAMP[i] }), data.funnel, countColumns),
        el('p', { className: 'small muted', text: 'Cada oferta cuenta en la etapa más alta que alcanzó según su historial (aunque luego se descartara).' })),
      panel('Por categoría', table(data.byProfile, rateColumns('Categoría'), 'Solo ofertas a las que has aplicado.')),
      panel('Por empresa (las 20 con más candidaturas)', table(data.byCompany, rateColumns('Empresa'), 'Solo ofertas a las que has aplicado.')));
  });
}
