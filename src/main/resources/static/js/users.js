// Settings panels about people: "Mi cuenta" (everyone) and "Usuarios" (admins only).
import { api } from './api.js';
import { el, clear, toast, copyText, confirmDialog, format } from './dom.js';

const MIN_PASSWORD = 10;

function passwordInput(name, autocomplete) {
  return el('input', { name, type: 'password', required: true, autocomplete, ...(autocomplete === 'new-password' ? { minLength: MIN_PASSWORD } : {}) });
}

/** The new password typed twice; an error message when it cannot be used, null when it can. */
function passwordProblem(password, repeated) {
  if (password.length < MIN_PASSWORD) return `La contraseña debe tener al menos ${MIN_PASSWORD} caracteres`;
  return password === repeated ? null : 'Las dos contraseñas nuevas no coinciden';
}

// ---------- Mi cuenta ----------

export function myAccountPanel(me) {
  return el('section', { className: 'panel' },
    el('h3', { text: 'Mi cuenta' }),
    el('p', { className: 'small muted', text: `Has entrado como ${me.nombreUsuario}.` }),
    changePasswordForm(me),
    tokenBlock(me));
}

function changePasswordForm(me) {
  const form = el('form', { className: 'form' },
    // Hidden, so the browser's password manager knows whose password is changing.
    el('input', { type: 'text', value: me.nombreUsuario, autocomplete: 'username', hidden: true, readOnly: true, tabIndex: -1 }),
    el('label', {}, 'Contraseña actual', passwordInput('actual', 'current-password')),
    el('label', {}, 'Nueva contraseña', passwordInput('nueva', 'new-password')),
    el('label', {}, 'Confirmar nueva contraseña', passwordInput('repetida', 'new-password')),
    el('button', { className: 'btn btn-primary', type: 'submit', text: 'Cambiar contraseña' }));
  form.addEventListener('submit', async e => {
    e.preventDefault();
    const problem = passwordProblem(form.nueva.value, form.repetida.value);
    if (problem) {
      toast(problem, true);
      return;
    }
    try {
      await api.changePassword({ contrasenaActual: form.actual.value, contrasenaNueva: form.nueva.value });
      form.reset();
      toast('Contraseña cambiada. Tus otras sesiones se han cerrado');
    } catch (err) {
      toast(err.message, true);
    }
  });
  return form;
}

function tokenBlock(me) {
  const box = el('div', { className: 'token-block' });

  function render(createdAt, newToken = null) {
    const generate = el('button', { className: 'btn', type: 'button', text: createdAt ? 'Rotar token' : 'Generar token' });
    generate.addEventListener('click', async () => {
      if (createdAt && !await confirmDialog('El token actual dejará de funcionar ahora mismo. ¿Generar uno nuevo?', 'Rotar token')) return;
      try {
        const created = await api.createToken();
        render(created.creadoEn, created.token);
      } catch (err) {
        toast(err.message, true);
      }
    });
    const revoke = createdAt && el('button', { className: 'btn', type: 'button', text: 'Revocar token' });
    revoke?.addEventListener('click', async () => {
      if (!await confirmDialog('Lo que use este token dejará de poder entrar. ¿Revocarlo?', 'Revocar token')) return;
      try {
        await api.revokeToken();
        render(null);
        toast('Token revocado');
      } catch (err) {
        toast(err.message, true);
      }
    });
    clear(box).append(
      el('h4', { text: 'Token de API (para Claude / scripts)' }),
      el('p', { className: 'small muted', text: createdAt ? `Hay un token activo, creado el ${format.dateTime(createdAt)}.` : 'No hay ningún token activo.' }),
      ...(newToken ? [newTokenBox(newToken)] : []),
      el('div', { className: 'row' }, generate, revoke));
  }

  render(me.tokenCreadoEn);
  return box;
}

function newTokenBox(token) {
  return el('div', { className: 'token-new' },
    el('p', { className: 'small', text: 'Copia este token ahora y guárdalo fuera del repositorio; por seguridad no se volverá a mostrar.' }),
    el('div', { className: 'row' },
      el('code', { className: 'token-value', text: token }),
      el('button', { className: 'btn btn-primary', type: 'button', text: 'Copiar',
        on: { click: async () => { await copyText(token); toast('Token copiado'); } } })));
}

// ---------- Usuarios (admins) ----------

export function usersPanel(users, me, reload) {
  return el('section', { className: 'panel', attrs: { style: 'grid-column:1/-1' } },
    el('h3', { text: 'Usuarios' }),
    el('p', { className: 'small muted', text: 'Un usuario no se borra: se desactiva. Al desactivarlo se cierran sus sesiones y se revoca su token.' }),
    el('div', { className: 'table-wrap' }, el('table', {},
      el('thead', {}, el('tr', {}, ['Usuario', 'Nombre', 'Rol', 'Último acceso', 'Activo', 'Contraseña'].map(t => el('th', { text: t, attrs: { scope: 'col' } })))),
      el('tbody', {}, users.map(u => userRow(u, me, reload))))),
    newUserForm(reload));
}

function userRow(user, me, reload) {
  const box = el('input', { type: 'checkbox', checked: user.activo, attrs: { 'aria-label': `Activar ${user.nombreUsuario}` } });
  box.addEventListener('change', async () => {
    const active = box.checked;
    const who = user.id === me.id ? 'tu propio usuario: saldrás ahora mismo' : user.nombreUsuario;
    if (!active && !await confirmDialog(`¿Desactivar ${who}?`, 'Desactivar')) {
      box.checked = true;
      return;
    }
    try {
      await api.updateUser(user.id, { activo: active });
      toast(`${user.nombreUsuario}: ${active ? 'activado' : 'desactivado'}`);
      reload();
    } catch (err) {
      box.checked = !active;
      toast(err.message, true);
    }
  });
  const password = user.id === me.id
    ? el('span', { className: 'small muted', text: 'En «Mi cuenta»' })
    : el('button', { className: 'btn', type: 'button', text: 'Cambiar clave', attrs: { 'aria-label': `Cambiar clave de ${user.nombreUsuario}` },
      on: { click: () => resetPasswordDialog(user) } });
  return el('tr', {}, el('td', { text: user.nombreUsuario }), el('td', { text: user.nombreVisible }),
    el('td', { text: user.esAdmin ? 'Admin' : 'Usuario' }),
    el('td', { className: 'small', text: user.ultimoAcceso ? format.dateTime(user.ultimoAcceso) : 'Nunca' }),
    el('td', {}, el('label', { className: 'switch' }, box)), el('td', {}, password));
}

function resetPasswordDialog(user) {
  const error = el('p', { className: 'form-error', attrs: { role: 'alert' } });
  const cancel = el('button', { className: 'btn', type: 'button', text: 'Cancelar' });
  const form = el('form', { className: 'confirm-body dialog-form' },
    el('h3', { text: `Nueva clave para ${user.nombreUsuario}` }),
    el('p', { className: 'small muted', text: 'Se cerrarán las sesiones que tenga abiertas.' }),
    el('label', {}, 'Nueva contraseña', passwordInput('nueva', 'new-password')),
    el('label', {}, 'Confirmar nueva contraseña', passwordInput('repetida', 'new-password')),
    error,
    el('div', { className: 'confirm-buttons' }, cancel, el('button', { className: 'btn btn-primary', type: 'submit', text: 'Cambiar clave' })));
  const dialog = el('dialog', { className: 'confirm-dialog' }, form);
  cancel.addEventListener('click', () => dialog.close());
  dialog.addEventListener('close', () => dialog.remove());
  form.addEventListener('submit', async e => {
    e.preventDefault();
    error.textContent = passwordProblem(form.nueva.value, form.repetida.value) ?? '';
    if (error.textContent) return;
    try {
      await api.updateUser(user.id, { contrasenaNueva: form.nueva.value });
      dialog.close();
      toast(`Clave de ${user.nombreUsuario} cambiada`);
    } catch (err) {
      error.textContent = err.message;
    }
  });
  document.body.append(dialog);
  dialog.showModal();
}

function newUserForm(reload) {
  const form = el('form', { className: 'form', attrs: { style: 'margin-top:1rem' } },
    el('label', {}, 'Usuario (en minúsculas)', el('input', { name: 'nombreUsuario', type: 'text', required: true, maxLength: 50,
      pattern: '[a-z0-9][a-z0-9._\\-]{1,49}', title: 'De 2 a 50 caracteres: minúsculas sin acentos, números, punto, guion o guion bajo',
      autocomplete: 'off', autocapitalize: 'none', spellcheck: false })),
    el('label', {}, 'Nombre visible', el('input', { name: 'nombreVisible', type: 'text', required: true, maxLength: 100, autocomplete: 'off' })),
    el('label', {}, `Contraseña inicial (mínimo ${MIN_PASSWORD})`, passwordInput('contrasenaInicial', 'new-password')),
    el('label', { className: 'check' }, el('input', { name: 'esAdmin', type: 'checkbox' }), 'Administrador'),
    el('button', { className: 'btn btn-primary', type: 'submit', text: 'Crear usuario' }));
  form.addEventListener('submit', async e => {
    e.preventDefault();
    try {
      const created = await api.createUser({
        nombreUsuario: form.nombreUsuario.value,
        nombreVisible: form.nombreVisible.value,
        contrasenaInicial: form.contrasenaInicial.value,
        esAdmin: form.esAdmin.checked,
      });
      toast(`Usuario ${created.nombreUsuario} creado`);
      reload();
    } catch (err) {
      toast(err.message, true);
    }
  });
  return form;
}
