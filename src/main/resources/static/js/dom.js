// Small DOM helpers. Data from the API is always inserted as text, never as HTML.

/** Creates an element. props: { className, text, attrs, on: { event: fn }, ...properties }. */
export function el(tag, props = {}, ...children) {
  const node = document.createElement(tag);
  const { className, text, attrs, on, ...rest } = props;
  if (className) node.className = className;
  if (text !== undefined && text !== null) node.textContent = String(text);
  if (attrs) for (const [k, v] of Object.entries(attrs)) if (v !== undefined && v !== null && v !== false) node.setAttribute(k, v === true ? '' : String(v));
  if (on) for (const [event, fn] of Object.entries(on)) node.addEventListener(event, fn);
  Object.assign(node, rest);
  for (const child of children.flat()) {
    if (child === null || child === undefined || child === false) continue;
    node.append(child instanceof Node ? child : document.createTextNode(String(child)));
  }
  return node;
}

export function clear(node) {
  node.replaceChildren();
  return node;
}

/** Only http(s) links are rendered as links. */
export function safeUrl(url) {
  return typeof url === 'string' && /^https?:\/\//i.test(url) ? url : null;
}

export function externalLink(url, text, className = 'btn') {
  const href = safeUrl(url);
  if (!href) return null;
  return el('a', { className, text, attrs: { href, target: '_blank', rel: 'noopener noreferrer' } });
}

/**
 * Yes/no question in a dialog centered on the screen (the browser's own confirm() sits at the top in Edge).
 * Resolves true on "Confirmar", false on "Cancelar", Escape or a click outside the box.
 */
export function confirmDialog(message, okText = 'Confirmar') {
  return new Promise(resolve => {
    const ok = el('button', { className: 'btn btn-primary', text: okText });
    const cancel = el('button', { className: 'btn', text: 'Cancelar' });
    const dialog = el('dialog', { className: 'confirm-dialog' }, el('div', { className: 'confirm-body' },
      el('p', { className: 'confirm-message', text: message }),
      el('div', { className: 'confirm-buttons' }, cancel, ok)));
    let answer = false;
    ok.addEventListener('click', () => { answer = true; dialog.close(); });
    cancel.addEventListener('click', () => dialog.close());
    dialog.addEventListener('click', e => { if (e.target === dialog) dialog.close(); });
    dialog.addEventListener('close', () => { dialog.remove(); resolve(answer); });
    document.body.append(dialog);
    dialog.showModal();
    ok.focus();
  });
}

let toastTimer;
export function toast(message, isError = false) {
  const box = document.getElementById('toast');
  box.textContent = message;
  box.classList.toggle('error', isError);
  box.hidden = false;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => { box.hidden = true; }, isError ? 7000 : 3000);
}

/** Copies text; falls back to a hidden textarea when the Clipboard API is not available (plain http). */
export async function copyText(text) {
  if (navigator.clipboard && window.isSecureContext) {
    await navigator.clipboard.writeText(text);
    return;
  }
  const area = el('textarea', { value: text, attrs: { readonly: true, 'aria-hidden': 'true' } });
  area.style.position = 'fixed';
  area.style.opacity = '0';
  document.body.append(area);
  area.select();
  document.execCommand('copy');
  area.remove();
}

const money = new Intl.NumberFormat('es-ES', { style: 'currency', currency: 'EUR', maximumFractionDigits: 0 });
const number = new Intl.NumberFormat('es-ES', { maximumFractionDigits: 1 });
const dateTime = new Intl.DateTimeFormat('es-ES', { dateStyle: 'medium', timeStyle: 'short' });

export const format = {
  money: v => (v === null || v === undefined ? '—' : money.format(Number(v))),
  number: v => (v === null || v === undefined ? '—' : number.format(Number(v))),
  percent: v => (v === null || v === undefined ? '—' : `${number.format(Number(v))} %`),
  dateTime: v => (v ? dateTime.format(new Date(v)) : '—'),
};
