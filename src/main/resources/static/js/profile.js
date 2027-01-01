// "Mi perfil" in Configuración: what the offers of this user are scored with.
import { api } from './api.js';
import { el, clear, toast } from './dom.js';

const LANGUAGES = [['ES', 'Español'], ['EN', 'Inglés'], ['CA', 'Catalán']];
const MAX_SKILLS = 100;

/** Empty box = "not said", which scores neutral. */
const numberOrNull = input => (input.value.trim() === '' ? null : Number(input.value));

export function profilePanel(profile, categories, onSaved) {
  const panel = el('section', { className: 'panel', id: 'my-profile', attrs: { style: 'grid-column:1/-1', tabindex: '-1' } });
  render(profile);
  return panel;

  function render(current) {
    clear(panel).append(
      el('h3', { text: 'Mi perfil' }),
      el('p', { className: 'small muted', text: 'Con estos datos se puntúan tus ofertas. Todo es opcional: lo que dejes vacío puntúa neutro. '
        + 'Los cambios valen para las ofertas que entren a partir de ahora; las que ya tienes guardadas no se recalculan.' }),
      profileForm(current, categories, saved => { render(saved); onSaved(); }));
  }
}

function profileForm(profile, categories, onSaved) {
  const city = el('input', { type: 'text', value: profile.ciudad ?? '', maxLength: 100, placeholder: 'Ej.: Barcelona', autocomplete: 'off' });
  const years = el('input', { type: 'number', value: profile.anosExperiencia ?? '', min: 0, max: 60, step: 1 });
  const salary = el('input', { type: 'number', value: profile.salarioReferencia ?? '', min: 1, max: 99999999, step: 'any', autocomplete: 'off' });
  const languages = LANGUAGES.map(([code, name]) => ({ code, name,
    box: el('input', { type: 'checkbox', checked: profile.idiomas.includes(code) }) }));
  const skills = skillsEditor(profile.habilidades, categories);
  const save = el('button', { className: 'btn btn-primary', type: 'submit', text: 'Guardar perfil' });

  const form = el('form', {},
    el('div', { className: 'form profile-fields' },
      field('Ciudad', city, 'Donde puedes trabajar presencial o híbrido, en España.'),
      field('Años de experiencia', years, 'Hasta cuántos años pedidos te encajan. Con 2, encajan las ofertas de 0 a 2 años.'),
      field('Salario de referencia (€ brutos al año)', salary, 'Solo orienta la nota: nunca descarta una oferta. Los demás usuarios no lo ven.')),
    el('fieldset', { className: 'profile-group' },
      el('legend', { text: 'Idiomas de tus CVs' }),
      el('div', { className: 'row' }, languages.map(l => el('label', { className: 'check-inline' }, l.box, l.name)))),
    skills.node,
    el('div', { className: 'actions' }, save));

  form.addEventListener('submit', async e => {
    e.preventDefault();
    // A skill typed but not added yet: the user expects it to be saved too.
    if (!skills.addPending()) return;
    save.disabled = true;
    try {
      const saved = await api.saveProfile({
        ciudad: city.value.trim() || null,
        anosExperiencia: numberOrNull(years),
        salarioReferencia: numberOrNull(salary),
        idiomas: languages.filter(l => l.box.checked).map(l => l.code),
        habilidades: skills.values(),
      });
      toast('Perfil guardado. Se usará con las ofertas nuevas');
      onSaved(saved);
    } catch (err) {
      toast(err.message, true);
    } finally {
      save.disabled = false;
    }
  });
  return form;
}

function field(label, input, help) {
  return el('label', {}, label, input, el('span', { className: 'small muted', text: help }));
}

/** The list of skills: { node, values(), addPending() }. */
function skillsEditor(initial, categories) {
  const skills = initial.map(s => ({ nombre: s.nombre, only: new Set(s.soloCategorias) }));
  const list = el('ul', { className: 'skill-list' });
  const input = el('input', { type: 'text', maxLength: 60, placeholder: 'Ej.: Java, geriatría', autocomplete: 'off', attrs: { 'aria-label': 'Nueva habilidad' } });
  const addButton = el('button', { className: 'btn', type: 'button', text: 'Añadir', on: { click: () => { addPending(); input.focus(); } } });
  input.addEventListener('keydown', e => {
    if (e.key === 'Enter' && !e.isComposing) {
      e.preventDefault(); // Enter adds the skill; it does not save the whole form
      addPending();
    }
  });

  /** Moves what is typed into the list. False if it could not be added. */
  function addPending() {
    const name = input.value.trim().replace(/\s+/g, ' ');
    if (!name) return true;
    if (skills.some(s => s.nombre.toLowerCase() === name.toLowerCase())) {
      toast(`«${name}» ya está en tu lista`, true);
      return false;
    }
    if (skills.length >= MAX_SKILLS) {
      toast(`Como mucho ${MAX_SKILLS} habilidades`, true);
      return false;
    }
    skills.push({ nombre: name, only: new Set() });
    input.value = '';
    render();
    return true;
  }

  function render() {
    clear(list).append(...(skills.length ? skills.map(skillRow) : [el('li', { className: 'small muted', text: 'Todavía no has añadido ninguna.' })]));
  }

  function skillRow(skill) {
    const summary = el('summary', {});
    const describe = () => {
      const names = categories.filter(c => skill.only.has(c.codigo)).map(c => c.nombreVisible);
      summary.textContent = names.length ? `Solo en: ${names.join(', ')}` : 'Cuenta en todas las categorías';
    };
    describe();
    return el('li', {},
      el('strong', { text: skill.nombre }),
      el('details', { className: 'small' }, summary,
        el('p', { className: 'muted', text: 'Marca categorías solo si esta habilidad no debe contar en las demás.' }),
        el('div', { className: 'row' }, categories.map(c => {
          const box = el('input', { type: 'checkbox', checked: skill.only.has(c.codigo) });
          box.addEventListener('change', () => {
            if (box.checked) skill.only.add(c.codigo); else skill.only.delete(c.codigo);
            describe();
          });
          return el('label', { className: 'check-inline' }, box, c.nombreVisible);
        }))),
      el('button', { className: 'btn', type: 'button', text: 'Quitar', attrs: { 'aria-label': `Quitar ${skill.nombre}` },
        on: { click: () => { skills.splice(skills.indexOf(skill), 1); render(); input.focus(); } } }));
  }

  render();
  return {
    node: el('fieldset', { className: 'profile-group' },
      el('legend', { text: 'Habilidades' }),
      el('p', { className: 'small muted', text: 'Escribe lo que sabes hacer de verdad, tal como lo pondría un anuncio. Vale cualquier sector.' }),
      list,
      el('div', { className: 'row' }, input, addButton)),
    values: () => skills.map(s => ({ nombre: s.nombre, soloCategorias: [...s.only] })),
    addPending,
  };
}
