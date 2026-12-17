// Thin wrapper over the REST API. Errors carry the server's "detail" message (problem+json).

async function request(method, url, body) {
  const options = { method, headers: { Accept: 'application/json' } };
  if (body !== undefined) {
    options.headers['Content-Type'] = 'application/json';
    options.body = JSON.stringify(body);
  }
  const response = await fetch(url, options);
  const text = await response.text();
  const data = text ? JSON.parse(text) : null;
  if (!response.ok) {
    const message = (data && (data.detail || data.title)) || `Error ${response.status}`;
    throw new Error(message);
  }
  return data;
}

export const api = {
  queue: params => request('GET', `/api/ofertas/cola?${new URLSearchParams(params)}`),
  offer: id => request('GET', `/api/ofertas/${encodeURIComponent(id)}`),
  changeState: (id, body) => request('PATCH', `/api/ofertas/${encodeURIComponent(id)}/estado`, body),
  analytics: () => request('GET', '/api/analytics'),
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
  categories: () => request('GET', '/api/categorias'),
  updateCategory: (code, body) => request('PATCH', `/api/categorias/${encodeURIComponent(code)}`, body),
  sheetPreview: body => request('POST', '/api/sheet/preview', body),
  sheetImport: body => request('POST', '/api/sheet/import', body),
  sheetImports: () => request('GET', '/api/sheet/imports'),
};
