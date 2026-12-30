// Login page. It imports nothing: before signing in, the server only gives out this file and the CSS.
const form = document.getElementById('login-form');
const error = document.getElementById('login-error');
const button = form.querySelector('button');

// Back to the dashboard, on the tab the user was in (it travels in the # of the address).
const enter = () => location.replace(`/${location.hash}`);
const csrfToken = () => document.cookie.match(/(?:^|; )XSRF-TOKEN=([^;]*)/)?.[1];

async function signIn(nombreUsuario, contrasena) {
  // Any answer from the server brings the CSRF cookie.
  if (!csrfToken()) await fetch('/api/health');
  const response = await fetch('/api/auth/login', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Accept: 'application/json', 'X-XSRF-TOKEN': csrfToken() ?? '' },
    body: JSON.stringify({ nombreUsuario, contrasena }),
  });
  if (response.ok) return;
  const problem = await response.json().catch(() => null);
  throw new Error(problem?.detail || `No se ha podido entrar (error ${response.status})`);
}

form.addEventListener('submit', async e => {
  e.preventDefault();
  error.textContent = '';
  button.disabled = true;
  try {
    await signIn(form.nombreUsuario.value, form.contrasena.value);
    enter();
  } catch (err) {
    // fetch() itself fails with a TypeError when the server cannot be reached.
    error.textContent = err instanceof TypeError ? 'No hay conexión con el servidor' : err.message;
    form.contrasena.value = '';
    form.contrasena.focus();
    button.disabled = false;
  }
});

// Already signed in: nothing to do here.
fetch('/api/auth/me').then(response => { if (response.ok) enter(); }).catch(() => {});
