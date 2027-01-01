// Thin wrapper over the REST API. Errors carry the server's "detail" message (problem+json).

const csrfToken = () => document.cookie.match(/(?:^|; )XSRF-TOKEN=([^;]*)/)?.[1];

/** Keeps the # so the user comes back to the same tab after signing in. */
export function goToLogin() {
  location.replace(`/login.html${location.hash}`);
}

async function request(method, url, body) {
  const options = { method, headers: { Accept: 'application/json' } };
  if (method !== 'GET') {
    // Proof that the request comes from this page. Any answer from the server brings the cookie.
    if (!csrfToken()) await fetch('/api/health');
    options.headers['X-XSRF-TOKEN'] = csrfToken() ?? '';
  }
  if (body !== undefined) {
    options.headers['Content-Type'] = 'application/json';
    options.body = JSON.stringify(body);
  }
  const response = await fetch(url, options);
  if (response.status === 401) {
    goToLogin();
    return new Promise(() => {}); // the page is leaving: do not flash an error meanwhile
  }
  const text = await response.text();
  const data = text ? JSON.parse(text) : null;
  if (!response.ok) {
    const message = (data && (data.detail || data.title)) || `Error ${response.status}`;
    throw new Error(message);
  }
  return data;
}

export const api = {
  me: () => request('GET', '/api/auth/me'),
  logout: () => request('POST', '/api/auth/logout'),
  changePassword: body => request('POST', '/api/auth/cambiar-clave', body),
  createToken: () => request('POST', '/api/auth/token'),
  revokeToken: () => request('DELETE', '/api/auth/token'),
  users: () => request('GET', '/api/usuarios'),
  createUser: body => request('POST', '/api/usuarios', body),
  updateUser: (id, body) => request('PATCH', `/api/usuarios/${encodeURIComponent(id)}`, body),
  queue: params => request('GET', `/api/ofertas/cola?${new URLSearchParams(params)}`),
  offer: id => request('GET', `/api/ofertas/${encodeURIComponent(id)}`),
  changeState: (id, body) => request('PATCH', `/api/ofertas/${encodeURIComponent(id)}/estado`, body),
  analytics: () => request('GET', '/api/analytics'),
  market: (period, category) => request('GET', `/api/market?${new URLSearchParams(category ? { period, category } : { period })}`),
  cvs: () => request('GET', '/api/cvs'),
  cvUrl: (file, download = false) => `/api/cvs/${encodeURIComponent(file)}${download ? '?download=true' : ''}`,
  accounts: () => request('GET', '/api/cuentas-portales'),
  createAccount: body => request('POST', '/api/cuentas-portales', body),
  domains: () => request('GET', '/api/dominios-bloqueados'),
  addDomain: body => request('POST', '/api/dominios-bloqueados', body),
  updateDomain: (id, body) => request('PATCH', `/api/dominios-bloqueados/${encodeURIComponent(id)}`, body),
  searchSources: () => request('GET', '/api/search/sources'),
  addSearchSource: body => request('POST', '/api/search/sources', body),
  updateSearchSource: (id, body) => request('PATCH', `/api/search/sources/${encodeURIComponent(id)}`, body),
  freshness: () => request('GET', '/api/search/freshness'),
  searchStatus: () => request('GET', '/api/search/status'),
  runSearch: () => request('POST', '/api/search/run'),
  profile: () => request('GET', '/api/perfil'),
  saveProfile: body => request('PUT', '/api/perfil', body),
  categories: () => request('GET', '/api/categorias'),
  updateCategory: (code, body) => request('PATCH', `/api/categorias/${encodeURIComponent(code)}`, body),
  sheetPreview: body => request('POST', '/api/sheet/preview', body),
  sheetImport: body => request('POST', '/api/sheet/import', body),
  sheetImports: () => request('GET', '/api/sheet/imports'),
};
