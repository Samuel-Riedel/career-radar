// Quick directory of portal accounts. Passwords are never stored: only where they are kept.
import { api } from './api.js';
import { el, clear, externalLink, toast, copyText, format } from './dom.js';
import { label, ACCESS_METHODS } from './labels.js';

export async function renderAccounts(root) {
  clear(root).append(el('p', { className: 'muted', text: 'Cargando…' }));
  try {
    const accounts = await api.accounts();
    clear(root).append(el('div', { className: 'stack' },
      el('section', { className: 'panel' },
        el('h3', { text: 'Directorio de cuentas' }),
        el('p', { className: 'small muted', text: 'Aquí nunca se guardan contraseñas: solo dónde están (tu gestor de contraseñas).' }),
        accounts.length === 0 ? el('p', { className: 'muted', text: 'Todavía no hay cuentas.' }) : accountTable(accounts)),
      newAccountForm(root)));
  } catch (e) {
    clear(root).append(el('div', { className: 'panel empty', text: `No se pudieron cargar las cuentas: ${e.message}` }));
  }
}

function accountTable(accounts) {
  return el('div', { className: 'table-wrap' }, el('table', {},
    el('thead', {}, el('tr', {}, ['Portal', 'Usuario / email', 'Acceso', 'Contraseña en', 'Notas', 'Actualizada', ''].map(t => el('th', { text: t, attrs: { scope: 'col' } })))),
    el('tbody', {}, accounts.map(a => el('tr', {},
      el('td', { text: a.portal }),
      el('td', {}, el('span', { text: a.usuarioEmail }), ' ',
        el('button', { className: 'btn', text: 'Copiar', attrs: { 'aria-label': `Copiar usuario de ${a.portal}` },
          on: { click: async () => { await copyText(a.usuarioEmail); toast('Usuario copiado'); } } })),
      el('td', { text: label(a.metodoAcceso) }),
      el('td', { text: a.referenciaGestorClaves }),
      el('td', { text: a.notas ?? '' }),
      el('td', { className: 'small', text: format.dateTime(a.actualizadoEn) }),
      el('td', {}, externalLink(a.urlLogin, 'Entrar')))))));
}

function newAccountForm(root) {
  const input = (name, text, type = 'text', extra = {}) => el('label', {}, text, el('input', { name, type, required: true, ...extra }));
  const form = el('form', { className: 'form' },
    input('portal', 'Portal', 'text', { maxLength: 100 }),
    input('usuarioEmail', 'Usuario / email', 'email', { maxLength: 255 }),
    el('label', {}, 'Método de acceso', el('select', { name: 'metodoAcceso' }, ACCESS_METHODS.map(m => el('option', { value: m, text: label(m) })))),
    input('urlLogin', 'URL de inicio de sesión', 'url'),
    input('referenciaGestorClaves', 'Dónde está la contraseña', 'text', { maxLength: 255, placeholder: 'Bitwarden - InfoJobs' }),
    el('label', {}, 'Notas', el('input', { name: 'notas', type: 'text', maxLength: 2000 })),
    el('button', { className: 'btn btn-primary', type: 'submit', text: 'Añadir cuenta' }));
  form.addEventListener('submit', async e => {
    e.preventDefault();
    const data = Object.fromEntries(new FormData(form));
    data.notas = data.notas?.trim() || null;
    try {
      await api.createAccount(data);
      toast(`Cuenta de ${data.portal} añadida`);
      renderAccounts(root);
    } catch (err) {
      toast(err.message, true);
    }
  });
  return el('section', { className: 'panel' }, el('h3', { text: 'Añadir cuenta' }), form);
}
