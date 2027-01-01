// Settings editable from the dashboard: own profile and account, users, active categories, blocked domains and CV status.
import { api } from './api.js';
import { el, clear, toast, format } from './dom.js';
import { profilePanel } from './profile.js';
import { myAccountPanel, usersPanel } from './users.js';

export async function renderSettings(root, onChange) {
  clear(root).append(el('p', { className: 'muted', text: 'Cargando…' }));
  try {
    const [me, profile, categories, domains, cvs] = await Promise.all([api.me(), api.profile(), api.categories(), api.domains(), api.cvs()]);
    const users = me.esAdmin ? await api.users() : null;
    clear(root).append(el('div', { className: 'grid grid-2' },
      profilePanel(profile, categories, onChange),
      categoriesPanel(categories, root, onChange),
      cvPanel(cvs, me),
      myAccountPanel(me),
      domainsPanel(domains, root, onChange, me.esAdmin),
      users && usersPanel(users, me, () => renderSettings(root, onChange))));
  } catch (e) {
    clear(root).append(el('div', { className: 'panel empty', text: `No se pudo cargar la configuración: ${e.message}` }));
  }
}

function categoriesPanel(categories, root, onChange) {
  return el('section', { className: 'panel' },
    el('h3', { text: 'Categorías activas' }),
    el('p', { className: 'small muted', text: 'Solo se procesan y se muestran las categorías activas. Para activar una, sus dos CVs tienen que estar en tu carpeta de CVs.' }),
    el('ul', { className: 'stack', attrs: { style: 'list-style:none;padding:0;gap:.6rem' } }, categories.map(c => {
      const box = el('input', { type: 'checkbox', checked: c.activa, attrs: { 'aria-label': `Activar ${c.nombreVisible}` } });
      box.addEventListener('change', async () => {
        try {
          await api.updateCategory(c.codigo, { activa: box.checked });
          toast(`${c.nombreVisible}: ${box.checked ? 'activada' : 'desactivada'}`);
          onChange();
        } catch (e) {
          box.checked = !box.checked;
          toast(e.message, true);
        }
      });
      return el('li', {}, el('label', { className: 'switch' }, box, el('span', { text: c.nombreVisible })),
        el('div', { className: 'small muted', text: `CVs: ${c.cvEsDefault} · ${c.cvEnDefault}` }));
    })));
}

function cvPanel(cvs, me) {
  return el('section', { className: 'panel' },
    el('h3', { text: `Tus CVs (./cvs/${me.nombreUsuario}/)` }),
    el('p', { className: 'small muted', text: 'Los PDFs se usan tal cual: el sistema nunca los genera ni los modifica.' }),
    el('ul', { attrs: { style: 'padding-left:1.1rem;margin:0' } }, cvs.map(c => el('li', {
      className: c.available ? 'status-ok' : 'status-missing',
      text: `${c.file} — ${c.available ? 'listo' : c.problem === 'FALTA' ? 'falta' : `problema: ${c.problem}`}`,
    }))));
}

/** The list is common to all users: everyone sees it, only an admin edits it. */
function domainsPanel(domains, root, onChange, canEdit) {
  const input = el('input', { type: 'text', placeholder: 'ejemplo.com o una URL', required: true, maxLength: 300, disabled: !canEdit, attrs: { 'aria-label': 'Dominio' } });
  const reason = el('input', { type: 'text', placeholder: 'Motivo (opcional)', maxLength: 500, disabled: !canEdit, attrs: { 'aria-label': 'Motivo' } });
  const form = el('form', { className: 'row', attrs: { style: 'margin-top:.75rem' } }, input, reason,
    el('button', { className: 'btn btn-primary', type: 'submit', text: 'Bloquear dominio', disabled: !canEdit }));
  form.addEventListener('submit', async e => {
    e.preventDefault();
    try {
      const created = await api.addDomain({ dominio: input.value, motivo: reason.value.trim() || null });
      toast(`Bloqueado: ${created.dominio}`);
      renderSettings(root, onChange);
    } catch (err) {
      toast(err.message, true);
    }
  });
  return el('section', { className: 'panel', attrs: { style: 'grid-column:1/-1' } },
    el('h3', { text: 'Dominios bloqueados' }),
    el('p', { className: 'small muted', text: 'Las ofertas de estos dominios (y sus subdominios) no se guardan. Para quitar uno, desactívalo.' }),
    !canEdit && el('p', { className: 'small', text: 'Solo el administrador edita la lista común de dominios bloqueados.' }),
    el('div', { className: 'table-wrap' }, el('table', {},
      el('thead', {}, el('tr', {}, ['Dominio', 'Motivo', 'Desde', 'Activo'].map(t => el('th', { text: t, attrs: { scope: 'col' } })))),
      el('tbody', {}, domains.map(d => {
        const box = el('input', { type: 'checkbox', checked: d.activo, disabled: !canEdit, attrs: { 'aria-label': `Bloquear ${d.dominio}` } });
        box.addEventListener('change', async () => {
          try {
            await api.updateDomain(d.id, { activo: box.checked });
            toast(`${d.dominio}: ${box.checked ? 'bloqueado' : 'desbloqueado'}`);
          } catch (e) {
            box.checked = !box.checked;
            toast(e.message, true);
          }
        });
        return el('tr', {}, el('td', { text: d.dominio }), el('td', { text: d.motivo ?? '' }),
          el('td', { className: 'small', text: format.dateTime(d.creadoEn) }), el('td', {}, el('label', { className: 'switch' }, box)));
      })))),
    form);
}

export function renderUpcoming(root) {
  const cards = [
    ['Lectura de respuestas por email', 'Leer tu correo (Outlook, Microsoft Graph) y mover cada oferta de estado sola cuando una empresa responda: entrevista, prueba técnica o rechazo.'],
    ['Más fuentes de ofertas', 'API oficial de InfoJobs (con clave de desarrollador) y más tableros públicos de empresas de Barcelona.'],
    ['Detección de reposts', 'Reconocer la misma oferta publicada otra vez (o en otro portal) aunque cambie la URL, y avisar de cuánto tiempo lleva abierta.'],
    ['Alertas', 'Aviso por Telegram o WhatsApp cuando entre una oferta con 90 o más, o cuando una candidatura cambie de estado.'],
    ['Borrador de presentación', 'Carta breve generada solo con lo que dice el CV asignado, lista para copiar (necesita los PDFs).'],
  ];
  clear(root).append(el('div', { className: 'stack' },
    el('p', { className: 'muted', text: 'Ideas para las siguientes versiones. Todavía no funcionan.' }),
    el('div', { className: 'grid grid-2' }, cards.map(([title, text]) => el('article', { className: 'upcoming-card' },
      el('div', { className: 'tag', text: 'Próximamente' }), el('h3', { text: title }), el('p', { className: 'small', text }))))));
}
