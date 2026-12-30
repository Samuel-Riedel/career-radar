// Review queue: filters, one card per offer, CV view/download, draft to copy and the state-change confirmation.
import { api } from './api.js';
import { el, clear, externalLink, toast, copyText, format, confirmDialog } from './dom.js';
import { label, STATES, PROFILES, JOB_GROUPS } from './labels.js';

const DEFAULT_FILTERS = {
  orden: 'SCORE_DESC', estado: 'DETECTADA,LISTA_PARA_REVISAR', perfil: '', puesto: '', nivel: '', modalidad: '',
  ventasEnFrio: 'INCLUIR', hoja: 'INCLUDE', scoreMinimo: '0', texto: '', limite: '200',
};
const SORTS = [
  ['SCORE_DESC', 'Mayor puntuación primero', 'de mayor a menor puntuación'],
  ['SCORE_ASC', 'Menor puntuación primero', 'de menor a mayor puntuación'],
  ['ADDED_NEWEST', 'Añadidas más recientes', 'las añadidas más recientemente primero'],
  ['ADDED_OLDEST', 'Añadidas más antiguas', 'las añadidas hace más tiempo primero'],
  ['PUBLISHED_NEWEST', 'Publicadas más recientes', 'las publicadas más recientemente primero (sin fecha, al final)'],
];
// Filters are remembered in this browser, so a reload or a tab change keeps them.
const STORAGE_KEY = 'career-radar.queue-filters';
// Kinds of job by title, across categories; a family with several also has an "all of these" option.
const JOB_OPTIONS = JOB_GROUPS.map(([family, groups]) => [family,
  [...(groups.length > 1 ? [[groups.map(([value]) => value).join(','), `${family}: todos`]] : []), ...groups]]);
const filters = { ...DEFAULT_FILTERS, ...savedFilters() };
// A remembered option that no longer exists would filter the list without showing it in the drop-down.
if (!JOB_OPTIONS.some(([, options]) => options.some(([value]) => value === filters.puesto))) filters.puesto = '';

function savedFilters() {
  try {
    const saved = JSON.parse(localStorage.getItem(STORAGE_KEY) ?? '{}');
    return Object.fromEntries(Object.entries(saved).filter(([k, v]) => k in DEFAULT_FILTERS && typeof v === 'string'));
  } catch {
    return {};
  }
}
let cvStatus = new Map();

// The last offer opened from the queue ("Abrir oferta" / "Ir a aplicar") stays marked, so it is easy to find
// again when coming back to set its state. Only one at a time; remembered in this browser across reloads.
const LAST_OPENED_KEY = 'career-radar.last-opened-offer';

function lastOpenedId() {
  try {
    return Number(localStorage.getItem(LAST_OPENED_KEY)) || null;
  } catch {
    return null;
  }
}

function markLastOpened(id) {
  try { localStorage.setItem(LAST_OPENED_KEY, String(id)); } catch { /* private mode: only marked until reload */ }
  document.querySelectorAll('.offer-last').forEach(card => card.classList.remove('offer-last'));
  document.getElementById(`oferta-${id}`)?.classList.add('offer-last');
  updateGoToLast();
}

/** Shows the "Ir a la última abierta" button only when that offer is in the current list. */
function updateGoToLast() {
  const button = document.getElementById('go-to-last');
  if (!button) return;
  const id = lastOpenedId();
  const card = id ? document.getElementById(`oferta-${id}`) : null;
  button.hidden = !card;
  if (card) button.textContent = `↓ Ir a la última abierta (#${id})`;
}

function scrollToLastOpened() {
  const id = lastOpenedId();
  document.getElementById(`oferta-${id}`)?.scrollIntoView({ behavior: 'smooth', block: 'center' });
}

export async function renderQueue(root) {
  clear(root);
  root.append(filterBar(root), el('div', { id: 'queue-list', className: 'stack' }, el('p', { className: 'muted', text: 'Cargando…' })));
  await loadList(root.querySelector('#queue-list'), true);
}

function filterBar(root) {
  const reload = () => {
    try { localStorage.setItem(STORAGE_KEY, JSON.stringify(filters)); } catch { /* private mode: not remembered */ }
    loadList(root.querySelector('#queue-list'));
  };
  const select = (name, options, text) => el('label', {}, text,
    el('select', { on: { change: e => { filters[name] = e.target.value; reload(); } } },
      options.map(([value, optionText]) => el('option', { value, text: optionText, selected: filters[name] === value }))));
  const jobGroups = el('label', {}, 'Tipo de puesto',
    el('select', { on: { change: e => { filters.puesto = e.target.value; reload(); } } },
      el('option', { value: '', text: 'Todos', selected: filters.puesto === '' }),
      JOB_OPTIONS.map(([family, options]) => el('optgroup', { attrs: { label: family } },
        options.map(([value, text]) =>
          el('option', { value, text, selected: filters.puesto === value }))))));
  let typing;
  const search = el('input', { type: 'search', value: filters.texto, attrs: { placeholder: 'Título, empresa o portal', maxlength: 200, style: 'width:14rem' },
    on: { input: e => { clearTimeout(typing); typing = setTimeout(() => { filters.texto = e.target.value.trim(); reload(); }, 350); } } });

  return el('div', { className: 'filters' },
    el('label', {}, 'Buscar', search),
    select('orden', SORTS.map(([value, text]) => [value, text]), 'Ordenar por'),
    select('estado', [
      ['DETECTADA,LISTA_PARA_REVISAR', 'Pendientes de revisar'],
      ['LISTA_PARA_REVISAR', 'Solo listas (≥ 90)'],
      ['APLICADA,PRUEBA_TECNICA,ENTREVISTA,OFERTA', 'En proceso'],
      ['CONTRATADO', 'Contratado'],
      ['DESCARTADA', 'Descartadas por mí'],
      ['RECHAZADA', 'Rechazadas por la empresa'],
      ['CADUCADA', 'Ya no existen'],
    ], 'Estado'),
    jobGroups,
    select('perfil', [['', 'Todas'], ...PROFILES.map(p => [p, label(p)])], 'Categoría'),
    select('nivel', [
      ['', 'Todos'],
      ['JUNIOR,ENTRY_LEVEL,NO_ESPECIFICADO', 'Ocultar mid y senior'],
      ['JUNIOR,ENTRY_LEVEL', 'Solo junior'],
    ], 'Nivel'),
    select('modalidad', [
      ['', 'Todas'],
      ['BARCELONA_PRESENCIAL,BARCELONA_HIBRIDO,CIUDAD_PRESENCIAL,CIUDAD_HIBRIDO,REMOTO_ESPANA', 'Mi ciudad o remoto España'],
      ['BARCELONA_PRESENCIAL,BARCELONA_HIBRIDO,CIUDAD_PRESENCIAL,CIUDAD_HIBRIDO', 'Solo mi ciudad'],
      ['REMOTO_ESPANA,REMOTO_INTERNACIONAL', 'Solo remoto'],
      ['REMOTO_ESPANA', 'Remoto España'],
      ['REMOTO_INTERNACIONAL', 'Remoto internacional'],
      ['OTRA', 'Otra ubicación'],
    ], 'Modalidad'),
    select('ventasEnFrio', [['INCLUIR', 'Mostrar'], ['EXCLUIR', 'Ocultar'], ['SOLO', 'Solo ventas en frío']], 'Ventas en frío'),
    // One click hides (or shows only) the offers that came from your daily sheet; nothing is deleted.
    select('hoja', [['INCLUDE', 'Mostrar'], ['EXCLUDE', 'Ocultar'], ['ONLY', 'Solo de la hoja']], 'Hoja diaria'),
    el('label', {}, 'Puntuación mínima',
      el('input', { type: 'number', min: 0, max: 100, value: filters.scoreMinimo, attrs: { style: 'width:6rem' },
        on: { change: e => { filters.scoreMinimo = String(Math.min(100, Math.max(0, Number(e.target.value) || 0))); reload(); } } })),
    select('limite', [['50', '50'], ['100', '100'], ['200', '200']], 'Mostrar'),
    el('button', { className: 'btn', text: 'Actualizar', on: { click: reload } }),
    el('button', { className: 'btn', text: 'Quitar filtros', on: { click: () => {
      Object.assign(filters, DEFAULT_FILTERS);
      try { localStorage.removeItem(STORAGE_KEY); } catch { /* ignore */ }
      renderQueue(root);
    } } }));
}

async function loadList(list, scrollToLast = false) {
  try {
    const params = Object.fromEntries(Object.entries(filters).filter(([, v]) => v !== ''));
    const [offers, cvs] = await Promise.all([api.queue(params), api.cvs()]);
    cvStatus = new Map(cvs.map(c => [c.file, c.available]));
    clear(list);
    if (offers.length === 0) {
      list.append(el('div', { className: 'panel empty', text: 'No hay ofertas con estos filtros.' }));
      return;
    }
    const order = (SORTS.find(([value]) => value === filters.orden) ?? SORTS[0])[2];
    const more = offers.length >= Number(filters.limite) ? ` Se muestran las primeras ${filters.limite}: sube "Mostrar" para ver más.` : '';
    list.append(el('div', { className: 'row' },
      el('p', { className: 'muted small', text: `${offers.length} oferta(s), ${order}.${more}` }),
      el('button', { className: 'btn', id: 'go-to-last', hidden: true, on: { click: scrollToLastOpened } })));
    offers.forEach(o => list.append(offerCard(o, () => loadList(list))));
    updateGoToLast();
    if (scrollToLast) scrollToLastOpened();
  } catch (e) {
    clear(list).append(el('div', { className: 'panel empty', text: `No se pudo cargar la cola: ${e.message}` }));
  }
}

function salaryText(o) {
  if (!o.salarioExplicito) return 'No publicado';
  const range = Number(o.salarioMin) === Number(o.salarioMax)
    ? format.money(o.salarioMin) : `${format.money(o.salarioMin)} – ${format.money(o.salarioMax)}`;
  return `${range} brutos/año${o.salarioPeriodoOrigen === 'MENSUAL' ? ' (mensual ×12)' : ''}`;
}

function offerCard(o, reload) {
  const cvReady = cvStatus.get(o.cvArchivo) === true;
  const facts = [
    ['Categoría / idioma', `${label(o.perfilAsignado)} · ${label(o.idioma)}${o.idioma === 'CA' ? ' (CV en español)' : ''}`],
    ['Modalidad', `${label(o.modalidad)}${o.ubicacion ? ` · ${o.ubicacion}` : ''}`],
    ['Nivel', label(o.nivel)],
    ['Horas semanales', o.horasSemanales == null ? 'No especificadas' : `${format.number(o.horasSemanales)} h`],
    ['Jornada', label(o.tipoJornada)],
    ['Contrato', label(o.tipoContrato)],
    ['Salario', salaryText(o)],
    ['Canal de envío', label(o.canalEnvio)],
    ['Probabilidad de llamada', label(o.probabilidadLlamada)],
    ['Detectada', format.dateTime(o.fechaDeteccion)],
  ];
  const score = el('div', { className: 'score', attrs: { role: 'img', 'aria-label': `Puntuación ${o.scoreCompatibilidad} de 100` } },
    el('span', { text: o.scoreCompatibilidad }));
  score.style.setProperty('--pct', o.scoreCompatibilidad);

  // The offer's database id: stays the same across reloads and filters, so "la #57" always means the same offer.
  const side = el('div', { className: 'offer-side' },
    score,
    el('span', { className: 'offer-id', text: `#${o.id}`, attrs: { title: `Oferta número ${o.id}` } }));

  return el('article', { className: `panel offer${o.id === lastOpenedId() ? ' offer-last' : ''}`, attrs: { id: `oferta-${o.id}` } },
    side,
    el('div', {},
      el('div', { className: 'row' },
        el('span', { className: 'offer-title', text: o.tituloPuesto }),
        languageFlag(o.idioma),
        levelBadge(o.nivel),
        o.estado === 'LISTA_PARA_REVISAR' ? el('span', { className: 'badge badge-ready', text: '✓ Lista para revisar' }) : el('span', { className: 'badge', text: label(o.estado) }),
        o.esVentaEnFrio ? el('span', { className: 'badge badge-cold', text: '☎ Ventas en frío' }) : null,
        o.importadaDeHoja ? el('span', { className: 'badge badge-sheet', text: '📄 Hoja', attrs: { title: 'Viene de tu hoja diaria' } }) : null,
        el('span', { className: 'badge badge-last', text: '👁 Última abierta', attrs: { title: 'La última oferta que abriste desde aquí' } })),
      el('div', { className: 'muted', text: `${o.empresa} · ${o.portalOrigen}` }),
      previousBlock(o),
      el('dl', { className: 'facts' }, facts.map(([k, v]) => el('div', {}, el('dt', { text: k }), el('dd', { text: v })))),
      o.tecnologias?.length ? el('div', { className: 'row' }, o.tecnologias.map(t => el('span', { className: 'chip', text: t }))) : null,
      cvBlock(o, cvReady),
      draftBlock(o),
      detailBlock(o),
      stateBlock(o, reload)));
}

const isRepeat = p => p.coincidencia !== 'SAME_COMPANY';
const applicationText = p => `«${p.tituloPuesto}» · ${p.empresa} · ${p.portalOrigen} · ${label(p.estado)}`
  + `${p.fechaAplicacion ? ` · ${format.dateTime(p.fechaAplicacion)}` : ''} (#${p.id})`;

/** Warns about offers you already applied to: the same job (strong), or other jobs in the same company (a quiet line). */
function previousBlock(o) {
  const previous = o.candidaturasPrevias ?? [];
  const repeats = previous.filter(isRepeat);
  const others = previous.filter(p => !isRepeat(p));
  const list = items => el('ul', {}, items.map(p => el('li', {}, applicationText(p), ' ', externalLink(p.urlOferta, 'Ver', '') )));
  return el('div', {},
    repeats.length ? el('div', { className: 'applied-warning', attrs: { role: 'note' } },
      el('strong', { text: repeats[0].coincidencia === 'SAME_JOB'
        ? '⚠ Ya aplicaste a un puesto igual o muy parecido en esta empresa'
        : '⚠ Posible repetida: aplicaste a un puesto con el mismo título (no se sabe si es la misma empresa)' }),
      list(repeats)) : null,
    others.length ? el('details', { className: 'small muted' },
      el('summary', { text: `Has aplicado a ${others.length === 1 ? 'otro puesto' : `otros ${others.length} puestos`} en esta empresa` }),
      list(others)) : null);
}

/** Language of the offer as a small flag plus its code: Catalonia, Spain or England. */
const LANGUAGE_FLAGS = {
  CA: ['flag-ca', 'CA', 'En catalán (se usa el CV en español)'],
  ES: ['flag-es', 'ES', 'En español'],
  EN: ['flag-en', 'EN', 'En inglés'],
};

function languageFlag(language) {
  const [cls, code, title] = LANGUAGE_FLAGS[language] ?? LANGUAGE_FLAGS.ES;
  return el('span', { className: 'badge badge-lang', attrs: { title, 'aria-label': title } },
    el('span', { className: `flag ${cls}`, attrs: { 'aria-hidden': 'true' } }), code);
}

/** Level at a glance: green junior, grey not stated, orange mid, red senior. */
const LEVEL_BADGES = {
  JUNIOR: ['level-junior', 'Junior'],
  ENTRY_LEVEL: ['level-junior', 'Junior · sin experiencia'],
  NO_ESPECIFICADO: ['level-unknown', 'Nivel no indicado'],
  MID: ['level-mid', 'Mid'],
  SENIOR: ['level-senior', 'Senior'],
};

function levelBadge(level) {
  const [cls, text] = LEVEL_BADGES[level] ?? LEVEL_BADGES.NO_ESPECIFICADO;
  return el('span', { className: `badge badge-level ${cls}`, text, attrs: { title: `Nivel: ${text}` } });
}

function cvBlock(o, cvReady) {
  return el('div', { className: 'row', attrs: { style: 'margin-top:.75rem' } },
    el('span', { className: 'small', text: `CV asignado: ${o.cvArchivo}` }),
    cvReady
      ? [el('a', { className: 'btn', text: 'Ver CV', attrs: { href: api.cvUrl(o.cvArchivo), target: '_blank', rel: 'noopener' } }),
        el('a', { className: 'btn', text: 'Descargar CV', attrs: { href: api.cvUrl(o.cvArchivo, true) } })]
      : el('span', { className: 'badge status-missing', text: `Falta el PDF en ${/_EN\.pdf$/.test(o.cvArchivo) ? 'inglés' : 'español'}` }),
    rememberOpen(externalLink(o.urlOferta, 'Abrir oferta'), o.id),
    rememberOpen(externalLink(o.urlAplicacion, 'Ir a aplicar'), o.id));
}

/** Marks the card as the last one opened on click or middle-click of its link. */
function rememberOpen(link, id) {
  if (!link) return null;
  link.addEventListener('click', () => markLastOpened(id));
  link.addEventListener('auxclick', e => { if (e.button === 1) markLastOpened(id); });
  return link;
}

function draftBlock(o) {
  if (!o.borradorPresentacion) {
    return el('div', { className: 'draft small muted', attrs: { style: 'margin-top:.6rem' },
      text: 'Borrador de presentación: pendiente (se generará a partir del CV asignado cuando estén los PDFs).' });
  }
  const area = el('textarea', { value: o.borradorPresentacion, attrs: { readonly: true, 'aria-label': 'Borrador de presentación' } });
  return el('div', { className: 'draft', attrs: { style: 'margin-top:.6rem' } },
    el('div', { className: 'row' }, el('strong', { className: 'small', text: 'Borrador de presentación' }),
      el('button', { className: 'btn', text: 'Copiar', on: { click: async () => { await copyText(area.value); toast('Borrador copiado'); } } })),
    area);
}

function detailBlock(o) {
  const body = el('div', { className: 'small muted', text: 'Cargando…' });
  const details = el('details', {}, el('summary', { className: 'small', text: 'Desglose de la puntuación e historial' }), body);
  details.addEventListener('toggle', async () => {
    if (!details.open || body.dataset.loaded) return;
    try {
      const detail = await api.offer(o.id);
      body.dataset.loaded = '1';
      clear(body).classList.remove('muted');
      const parts = detail.desgloseScore?.componentes ?? [];
      body.append(
        el('div', { className: 'bars', attrs: { style: 'margin:.5rem 0' } }, parts.flatMap(c => {
          const bar = el('div', { className: 'bar' });
          bar.style.width = `${(c.puntos / c.maximo) * 100}%`;
          return [el('div', { className: 'bar-label', text: label(c.clave) }),
            el('div', { className: 'bar-track' }, bar, el('span', { className: 'bar-value', text: `${c.puntos}/${c.maximo}` }))];
        })),
        el('ul', { className: 'history' }, parts.flatMap(c => c.motivos.map(m => el('li', { text: `${label(c.clave)}: ${m}` })))),
        el('h3', { text: 'Historial', attrs: { style: 'margin-top:.75rem' } }),
        el('ol', { className: 'history' }, detail.historial.map(h => el('li', {
          text: `${format.dateTime(h.cambiadoEn)} · ${h.estadoAnterior ? label(h.estadoAnterior) + ' → ' : ''}${label(h.estadoNuevo)}${h.comentario ? ` · ${h.comentario}` : ''}`,
        }))));
    } catch (e) {
      clear(body).append(`No se pudo cargar: ${e.message}`);
    }
  });
  return details;
}

function stateBlock(o, reload) {
  const options = STATES.filter(s => s !== o.estado && !(s === 'LISTA_PARA_REVISAR' && o.scoreCompatibilidad < 90));
  const select = el('select', { attrs: { 'aria-label': 'Nuevo estado' } },
    el('option', { value: '', text: 'Cambiar estado…' }), options.map(s => el('option', { value: s, text: label(s) })));
  const comment = el('input', { type: 'text', placeholder: 'Comentario (opcional)', attrs: { maxlength: 2000, 'aria-label': 'Comentario' } });
  const reason = el('input', { type: 'text', placeholder: 'Motivo del descarte', hidden: true, attrs: { maxlength: 2000, 'aria-label': 'Motivo del descarte' } });
  const confirm = el('button', { className: 'btn btn-primary', text: 'Confirmar', disabled: true });
  select.addEventListener('change', () => {
    confirm.disabled = !select.value;
    reason.hidden = !['DESCARTADA', 'RECHAZADA'].includes(select.value);
    reason.placeholder = select.value === 'RECHAZADA' ? 'Motivo (ej.: tras la entrevista)' : 'Motivo del descarte';
  });
  confirm.addEventListener('click', async () => {
    const next = select.value;
    const repeat = (o.candidaturasPrevias ?? []).find(isRepeat);
    const note = next === 'APLICADA' ? `${repeat ? `\n\n⚠ Ojo, ya consta una candidatura parecida: ${applicationText(repeat)}.` : ''}`
      + '\n\nEsto NO envía nada: solo registra que tú ya has aplicado.' : '';
    if (!await confirmDialog(`¿Pasar "${o.tituloPuesto}" (${o.empresa}) de ${label(o.estado)} a ${label(next)}?${note}`)) return;
    try {
      confirm.disabled = true;
      await api.changeState(o.id, {
        estado: next,
        comentario: comment.value.trim() || null,
        motivoDescarte: ['DESCARTADA', 'RECHAZADA'].includes(next) ? (reason.value.trim() || null) : null,
      });
      toast(`Estado cambiado a ${label(next)}`);
      reload();
    } catch (e) {
      confirm.disabled = false;
      toast(e.message, true);
    }
  });
  return el('div', { className: 'actions' }, select, reason, comment, confirm);
}
