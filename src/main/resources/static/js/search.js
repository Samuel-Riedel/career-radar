// "Búsqueda" tab: the automatic search sources, their last result and a button to run now.
import { api } from './api.js';
import { el, clear, toast, format } from './dom.js';
import { label, SOURCE_KINDS, KINDS_WITH_LOCATION } from './labels.js';

let poll;

export async function renderSearch(root) {
  clearTimeout(poll);
  clear(root).append(el('p', { className: 'muted', text: 'Cargando…' }));
  try {
    const [sources, status] = await Promise.all([api.searchSources(), api.searchStatus()]);
    clear(root).append(el('div', { className: 'stack' },
      statusPanel(status, root),
      sourcesPanel(sources, status, root),
      newSourceForm(root)));
    if (status.running) poll = setTimeout(() => renderSearch(root), 4000);
  } catch (e) {
    clear(root).append(el('div', { className: 'panel empty', text: `No se pudo cargar la búsqueda: ${e.message}` }));
  }
}

function statusPanel(status, root) {
  const s = status.lastSummary;
  const missing = Object.entries(status.keysConfigured).filter(([, ok]) => !ok).map(([k]) => label(k));
  const run = el('button', { className: 'btn btn-primary', text: status.running ? 'Buscando…' : 'Buscar ahora', disabled: status.running });
  run.addEventListener('click', async () => {
    try {
      await api.runSearch();
      toast('Búsqueda iniciada');
      renderSearch(root);
    } catch (e) {
      toast(e.message, true);
    }
  });
  return el('section', { className: 'panel' },
    el('h3', { text: 'Búsqueda automática' }),
    el('p', { className: 'small muted', text: 'Solo APIs públicas u oficiales: nunca entra en tus cuentas, nunca aplica a nada y se para si un sitio lo limita. Se ejecuta sola a las 8:00, 14:00 y 20:00.' }),
    el('div', { className: 'row' }, run,
      el('span', { className: 'small', text: status.lastFinishedAt ? `Última: ${format.dateTime(status.lastFinishedAt)}` : 'Todavía no se ha ejecutado desde que arrancó la app.' })),
    s ? el('p', { className: 'small', text: `${s.found} encontradas · ${s.created} nuevas · ${s.duplicates} ya estaban · ${s.excluded} descartadas por filtros · ${s.failedSources} fuentes con error` }) : null,
    missing.length ? el('p', { className: 'small status-missing', text: `Sin clave (se saltan): ${missing.join(', ')}. Se añaden en ~/career-radar/.env.` }) : null);
}

function sourcesPanel(sources, status, root) {
  return el('section', { className: 'panel' },
    el('h3', { text: 'Fuentes' }),
    el('div', { className: 'table-wrap' }, el('table', {},
      el('thead', {}, el('tr', {}, ['Tipo', 'Búsqueda / empresa', 'Lugar', 'Última pasada', 'Resultado', 'Activa'].map(t => el('th', { text: t, attrs: { scope: 'col' } })))),
      el('tbody', {}, sources.map(src => {
        const box = el('input', { type: 'checkbox', checked: src.active, attrs: { 'aria-label': `Activar ${src.target}` } });
        box.addEventListener('change', async () => {
          try {
            await api.updateSearchSource(src.id, { active: box.checked });
            toast(`${src.target}: ${box.checked ? 'activada' : 'desactivada'}`);
          } catch (e) {
            box.checked = !box.checked;
            toast(e.message, true);
          }
        });
        const result = src.lastStatus
          ? el('span', { className: src.lastStatus === 'OK' ? 'status-ok' : 'status-missing', text: `${label(src.lastStatus)}${src.lastMessage ? ` · ${src.lastMessage}` : ''}` })
          : el('span', { className: 'muted', text: '—' });
        return el('tr', {},
          el('td', { text: label(src.kind) }),
          el('td', { text: src.target }),
          el('td', { text: src.location ?? (src.kind === 'FEINA_ACTIVA' ? 'Toda Cataluña' : KINDS_WITH_LOCATION.includes(src.kind) ? 'Toda España' : 'Barcelona / España / remoto') }),
          el('td', { className: 'small', text: format.dateTime(src.lastRunAt) }),
          el('td', { className: 'small' }, result),
          el('td', {}, el('label', { className: 'switch' }, box)));
      })))));
}

function newSourceForm(root) {
  const kind = el('select', { name: 'kind' }, SOURCE_KINDS.map(k => el('option', { value: k, text: label(k) })));
  const target = el('input', { name: 'target', type: 'text', required: true, maxLength: 200, placeholder: 'java junior  ·  o el enlace de empleo de la empresa' });
  const location = el('input', { name: 'location', type: 'text', maxLength: 100, placeholder: 'Barcelona (vacío = toda España)' });
  const form = el('form', { className: 'form' },
    el('label', {}, 'Tipo', kind), el('label', {}, 'Búsqueda o tablero', target), el('label', {}, 'Lugar', location),
    el('button', { className: 'btn btn-primary', type: 'submit', text: 'Añadir fuente' }));
  kind.addEventListener('change', () => { location.disabled = !KINDS_WITH_LOCATION.includes(kind.value); });
  form.addEventListener('submit', async e => {
    e.preventDefault();
    try {
      await api.addSearchSource({ kind: kind.value, target: target.value, location: location.disabled ? null : (location.value.trim() || null) });
      toast('Fuente añadida');
      renderSearch(root);
    } catch (err) {
      toast(err.message, true);
    }
  });
  return el('section', { className: 'panel' }, el('h3', { text: 'Añadir fuente' }),
    el('p', { className: 'small muted', text: 'InfoJobs, Adzuna y Jooble: palabras clave + lugar (en InfoJobs, el nombre de la provincia). Feina Activa: palabras con las que empieza alguna palabra del título (informat encuentra informático e informàtic) + municipio (vacío = toda Cataluña). Get on Board: palabras clave (guarda solo remoto o España). Greenhouse, Lever y Ashby: el enlace de empleo de la empresa (o solo el nombre de su tablero), p. ej. https://jobs.ashbyhq.com/capchase.' }),
    form);
}
