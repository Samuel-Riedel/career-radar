// "Hoja diaria" tab: upload Samuel's daily sheet (CSV), see what would happen to every row, then import.
import { api } from './api.js';
import { el, clear, toast, format, externalLink } from './dom.js';
import { label } from './labels.js';

const OUTCOMES = {
  NEW: ['Nueva', 'badge-ready'],
  DUPLICATE: ['Ya la tenías', ''],
  REPEATED_IN_FILE: ['Repetida en la hoja', ''],
  EXCLUDED: ['Descartada', 'badge-cold'],
  INVALID: ['Con error', 'badge-cold'],
};
const MAX_BYTES = 5_000_000;

export async function renderSheet(root) {
  clear(root).append(el('div', { className: 'stack' },
    uploadPanel(root),
    el('div', { id: 'sheet-report' }),
    el('section', { className: 'panel', id: 'sheet-history' }, el('p', { className: 'muted', text: 'Cargando…' }))));
  loadHistory(root.querySelector('#sheet-history'));
}

function uploadPanel(root) {
  const input = el('input', { type: 'file', attrs: { accept: '.csv,text/csv', 'aria-label': 'Archivo CSV de tu hoja' } });
  const button = el('button', { className: 'btn btn-primary', text: 'Ver vista previa', disabled: true });
  input.addEventListener('change', () => { button.disabled = !input.files.length; });
  button.addEventListener('click', async () => {
    const file = input.files[0];
    if (!file) return;
    if (file.size > MAX_BYTES) {
      toast('El archivo es demasiado grande (máximo 5 MB)', true);
      return;
    }
    button.disabled = true;
    button.textContent = 'Analizando…';
    try {
      const content = await file.text();
      const report = await api.sheetPreview({ fileName: file.name, content });
      showReport(root, report, { fileName: file.name, content });
    } catch (e) {
      toast(e.message, true);
    } finally {
      button.disabled = false;
      button.textContent = 'Ver vista previa';
    }
  });
  return el('section', { className: 'panel' },
    el('h3', { text: 'Importar tu hoja diaria' }),
    el('p', { className: 'small muted', text: 'En Google Sheets abre la pestaña de las ofertas y usa Archivo → Descargar → Valores separados por comas (.csv). '
      + 'Primero verás qué pasaría con cada fila; no se guarda nada hasta que pulses "Importar". Cada hoja importada se guarda tal cual como copia.' }),
    el('div', { className: 'row' }, input, button));
}

function showReport(root, report, file) {
  const box = root.querySelector('#sheet-report');
  const saved = report.importId != null;
  let shown = 'ALL';
  const table = el('div', { className: 'table-wrap' });
  const draw = () => clear(table).append(rowsTable(report.results.filter(r => shown === 'ALL' || r.outcome === shown)));

  const filter = el('select', { on: { change: e => { shown = e.target.value; draw(); } } },
    el('option', { value: 'ALL', text: `Todas (${report.rows})` }),
    Object.entries(OUTCOMES).map(([value, [text]]) =>
      el('option', { value, text: `${text} (${report.results.filter(r => r.outcome === value).length})` })));

  const actions = saved
    ? el('p', { className: 'status-ok', text: `✓ Importada: ${report.newOffers} ofertas nuevas y ${report.statesApplied} estados copiados de tu hoja. Las verás en la Cola de revisión con la etiqueta "Hoja".` })
    : el('div', { className: 'row' },
        el('button', { className: 'btn btn-primary', text: `Importar ${report.newOffers} nuevas${report.statesApplied ? ` y copiar ${report.statesApplied} estados` : ''}`,
          disabled: report.newOffers === 0 && report.statesApplied === 0,
          on: { click: async e => {
            e.target.disabled = true;
            try {
              const done = await api.sheetImport(file);
              toast(`Importadas ${done.newOffers} ofertas nuevas`);
              showReport(root, done, file);
              loadHistory(root.querySelector('#sheet-history'));
            } catch (err) {
              e.target.disabled = false;
              toast(err.message, true);
            }
          } } }),
        el('button', { className: 'btn', text: 'Cancelar', on: { click: () => clear(box) } }));

  clear(box).append(el('section', { className: 'panel' },
    el('h3', { text: saved ? `Resultado de ${report.fileName}` : `Vista previa de ${report.fileName}` }),
    el('p', { className: 'small', text: `${report.rows} filas · ${report.newOffers} nuevas · ${report.duplicates} ya las tenías · `
      + `${report.repeatedInFile} repetidas en la hoja · ${report.excluded} descartadas · ${report.invalid} con error · `
      + `${report.statesApplied} estados de tu hoja que se copian` }),
    el('p', { className: 'small muted', text: 'Los estados de tu hoja (Aplicado, Descartado, No existe, En proceso) solo se copian a ofertas que aún están pendientes de revisar: nunca deshacen lo que ya cambiaste aquí.' }),
    actions,
    el('label', {}, 'Mostrar ', filter),
    table));
  draw();
}

function rowsTable(results) {
  if (results.length === 0) return el('p', { className: 'muted', text: 'No hay filas de este tipo.' });
  return el('table', {},
    el('thead', {}, el('tr', {}, ['Fila', 'Puesto', 'Resultado', 'Categoría', 'Puntuación', 'Estado en tu hoja', 'Motivo'].map(t => el('th', { text: t, attrs: { scope: 'col' } })))),
    el('tbody', {}, results.map(r => {
      const [text, css] = OUTCOMES[r.outcome];
      return el('tr', {},
        el('td', { text: r.row }),
        el('td', {}, el('div', { text: r.title }), el('div', { className: 'small muted' }, `${r.company} · ${r.platform || ''} `, externalLink(r.url, 'Abrir', 'small'))),
        el('td', {}, el('span', { className: `badge ${css}`, text })),
        el('td', { text: r.category ? `${label(r.category)}${r.language ? ` · ${r.language}` : ''}` : '—' }),
        el('td', { text: r.score ?? '—' }),
        el('td', { text: r.sheetState ? `${r.sheetState}${r.stateApplies ? ` → ${label(r.targetState)}` : ''}` : '—' }),
        el('td', { className: 'small', text: r.reason ?? '' }));
    })));
}

async function loadHistory(panel) {
  try {
    const imports = await api.sheetImports();
    clear(panel).append(el('h3', { text: 'Hojas importadas' }),
      imports.length === 0
        ? el('p', { className: 'muted', text: 'Todavía no has importado ninguna hoja.' })
        : el('div', { className: 'table-wrap' }, el('table', {},
          el('thead', {}, el('tr', {}, ['Fecha', 'Archivo', 'Filas', 'Nuevas', 'Ya estaban', 'Descartadas', 'Estados copiados'].map(t => el('th', { text: t, attrs: { scope: 'col' } })))),
          el('tbody', {}, imports.map(i => el('tr', {},
            el('td', { text: format.dateTime(i.importedAt) }), el('td', { text: i.fileName }), el('td', { text: i.rows }),
            el('td', { text: i.newOffers }), el('td', { text: i.duplicates }), el('td', { text: i.discarded }),
            el('td', { text: i.statesApplied })))))));
  } catch (e) {
    clear(panel).append(el('p', { className: 'muted', text: `No se pudo cargar el historial: ${e.message}` }));
  }
}
