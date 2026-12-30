// Spanish labels for the enum values the API returns (the UI is in Spanish).

const LABELS = {
  DEV: 'Desarrollo', IT: 'IT / Sistemas / QA', MOD_OPS: 'OSINT / Fraude', CALL_CENTER: 'Atención al cliente', BACK_OFFICE: 'Back office y moderación',
  EXPLORAR: 'Por descubrir',
  ES: 'Español', EN: 'Inglés', CA: 'Catalán',
  BARCELONA_PRESENCIAL: 'Barcelona presencial', BARCELONA_HIBRIDO: 'Barcelona híbrido',
  CIUDAD_PRESENCIAL: 'Presencial en tu ciudad', CIUDAD_HIBRIDO: 'Híbrido en tu ciudad',
  REMOTO_ESPANA: 'Remoto (España)', REMOTO_INTERNACIONAL: 'Remoto internacional', OTRA: 'Otra ubicación',
  JUNIOR: 'Junior', ENTRY_LEVEL: 'Sin experiencia', MID: 'Mid', SENIOR: 'Senior', NO_ESPECIFICADO: 'No especificado',
  COMPLETA: 'Completa', PARCIAL: 'Parcial', INTENSIVA: 'Intensiva', TURNOS: 'Turnos', NO_ESPECIFICADA: 'No especificada',
  INDEFINIDO: 'Indefinido', FIJO_DISCONTINUO: 'Fijo discontinuo', TEMPORAL: 'Temporal', FORMATIVO: 'Formativo',
  PRACTICAS_CURRICULARES: 'Prácticas curriculares', AUTONOMO_B2B: 'Autónomo / B2B',
  PORTAL_INTERNO: 'Portal (botón aplicar)', ATS_EXTERNO: 'ATS externo', EMAIL_DIRECTO: 'Email directo', FORMULARIO_WEB: 'Formulario web',
  ALTA: 'Alta', MEDIA: 'Media', BAJA: 'Baja',
  DETECTADA: 'Detectada', LISTA_PARA_REVISAR: 'Lista para revisar', APLICADA: 'Aplicada', PRUEBA_TECNICA: 'Prueba técnica',
  ENTREVISTA: 'Entrevista', OFERTA: 'Oferta', CONTRATADO: 'Contratado', DESCARTADA: 'Descartada (por mí)', RECHAZADA: 'Rechazada por la empresa', CADUCADA: 'Ya no existe',
  PASSWORD: 'Contraseña (en el gestor)', GOOGLE_OAUTH: 'Google', GITHUB_OAUTH: 'GitHub', MAGIC_LINK: 'Enlace mágico',
  ANUAL: 'anual', MENSUAL: 'mensual ×12',
  UNDER_30: 'Menos de 30 h', FROM_30_TO_37: '30 a 37 h', FROM_37_5_TO_40: '37,5 a 40 h', OVER_40: 'Más de 40 h', NOT_SPECIFIED: 'No especificadas',
  UNDER_18K: '< 18k', FROM_18K_TO_21K: '18k–21k', FROM_21K_TO_24K: '21k–24k', FROM_24K_TO_28K: '24k–28k', FROM_28K_TO_35K: '28k–35k', FROM_35K: '≥ 35k',
  DETECTED: 'Detectadas', APPLIED: 'Aplicadas', TEST_OR_INTERVIEW: 'Prueba técnica o entrevista', OFFER: 'Oferta recibida', HIRED: 'Contratado',
  ADZUNA: 'Adzuna', JOOBLE: 'Jooble', GREENHOUSE: 'Greenhouse (empresa)', LEVER: 'Lever (empresa)', GETONBRD: 'Get on Board', INFOJOBS: 'InfoJobs', ASHBY: 'Ashby (empresa)', FEINA_ACTIVA: 'Feina Activa (SOC)',
  OK: 'OK', ERROR: 'Error', BLOCKED: 'Bloqueada por el sitio', NO_KEY: 'Falta la clave',
  rol: 'Rol y tareas', tecnologias: 'Tecnologías y habilidades', nivel: 'Nivel y experiencia', condiciones: 'Contrato, jornada y salario', ubicacion: 'Ubicación e idioma',
};

export const label = key => LABELS[key] ?? key ?? '—';

/** States the user can move an offer to (the system never moves it to APLICADA by itself). */
export const STATES = ['DETECTADA', 'LISTA_PARA_REVISAR', 'APLICADA', 'PRUEBA_TECNICA', 'ENTREVISTA', 'OFERTA', 'CONTRATADO', 'DESCARTADA', 'RECHAZADA', 'CADUCADA'];
export const PROFILES = ['DEV', 'IT', 'MOD_OPS', 'CALL_CENTER', 'BACK_OFFICE', 'EXPLORAR'];
export const SOURCE_KINDS = ['INFOJOBS', 'FEINA_ACTIVA', 'ADZUNA', 'JOOBLE', 'GETONBRD', 'GREENHOUSE', 'LEVER', 'ASHBY'];
/** Sources whose API takes a place; the others are filtered to Barcelona / Spain / remote. */
export const KINDS_WITH_LOCATION = ['ADZUNA', 'JOOBLE', 'INFOJOBS', 'FEINA_ACTIVA'];
export const ACCESS_METHODS = ['PASSWORD', 'GOOGLE_OAUTH', 'GITHUB_OAUTH', 'MAGIC_LINK'];
/** Kinds of job for the queue filter (JobGroup in the backend), by family. */
export const JOB_GROUPS = [
  ['Contenido, fraude y KYC', [['TRUST_SAFETY', 'Trust & Safety'], ['OSINT', 'OSINT / Investigación'], ['CONTENT', 'Contenido: calidad, operaciones y moderación'], ['FRAUD', 'Fraude'], ['KYC', 'KYC / prevención de blanqueo']]],
  ['Soporte y QA', [['SUPPORT', 'Soporte técnico, helpdesk y aplicaciones'], ['QA', 'QA / Tester']]],
  ['Oficina', [['OFFICE', 'Back office, administrativo y operations assistant']]],
  ['Programación', [['BACKEND', 'Java / Backend'], ['JUNIOR_DEV', 'Prácticas DAM / Programador junior']]],
];
