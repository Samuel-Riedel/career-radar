

## Convenciones

- Lista de tareas compartida del homelab: `~/TODO.md`. Revísala al empezar y actualízala al terminar o al añadir tareas.
- Si este proyecto deja algo ejecutándose en el servidor (contenedor Docker, servicio o timer de systemd, cron, script programado),
  crea su manual en `~/CLAUDE-HOMELAB/manuales/` en dos versiones (`career-radar-ES.md` y `career-radar-EN.md`)
  y añádelo a `README-ES.md` y `README-EN.md`, según la regla del `CLAUDE.md` global.
- Nunca guardes contraseñas, tokens ni claves en el código ni en los manuales: usa un archivo `.env` (fuera de git) e indica dónde está.
# Especificación del Proyecto: Sistema de Asistencia a la Búsqueda de Empleo y Dashboard Analítico

## 1. Propósito y Flujo Operativo
Construir un sistema modular que automatice el descubrimiento, filtrado, clasificación, puntuación de compatibilidad y preparación de candidaturas, manteniendo **aprobación humana obligatoria** antes de cualquier envío externo.

Flujo estricto:
1. Descubrir / ingestar vacantes.
2. Aplicar filtros de exclusión e inclusión.
3. Clasificar categoría (`DEV`, `IT`, `MOD_OPS`, `CALL_CENTER`, `BACK_OFFICE`, `EXPLORAR`; solo se procesan las activas), detectar idioma (`ES`, `EN`, `CA`) y asignar uno de los PDFs estáticos.
4. Calcular puntuación de compatibilidad (`0–100 %`) con desglose transparente.
5. Guardar en base de datos sin sobrescribir históricos (`DETECTADA` o `LISTA_PARA_REVISAR` si ≥ 90 %).
6. Mostrar en el Dashboard para revisión humana (`APLICADA`, `DESCARTADA`, `PRUEBA_TECNICA`, `ENTREVISTA`, `OFERTA`, `CONTRATADO`, `RECHAZADA`, `CADUCADA`).

## 2. Reglas Estrictas (PROHIBIDO VIOLAR)
1. **Control humano en envíos:** NUNCA enviar candidaturas automáticamente ni intentar evadir CAPTCHAs o protecciones anti-bot. El sistema prepara el paquete y espera confirmación explícita del usuario.
2. **CVs estáticos verificados:** NUNCA generar, modificar ni reescribir PDFs de CV al vuelo, ni inventar experiencia, fechas o habilidades. Usar exclusivamente los archivos PDF fijos ubicados en `./cvs/`:
   - `CV_Dev_ES.pdf` / `CV_Dev_EN.pdf`
   - `CV_IT_ES.pdf` / `CV_IT_EN.pdf`
   - `CV_ModOps_ES.pdf` / `CV_ModOps_EN.pdf`
   - `CV_BackOffice_ES.pdf` / `CV_BackOffice_EN.pdf` (los dos existen desde el 2026-12-19; sirven para back office y moderación)
   - `CV_CallCenter_ES.pdf` / `CV_CallCenter_EN.pdf` y `CV_Explorar_ES.pdf` / `CV_Explorar_EN.pdf` (pendientes: los creará Samuel). Una categoría puede estar activa aunque falte su CV: sus ofertas se buscan y puntúan, y el dashboard avisa "Falta el PDF" hasta que exista
3. **Integridad de datos y cero sobrescritura:** NUNCA borrar ni modificar registros históricos existentes. Toda inserción debe ser idempotente (deduplicación por `url_oferta` o hash normalizado de `empresa + titulo + portal_origen`).
4. **Infraestructura existente (PostgreSQL):** NO crear nuevos contenedores Docker de PostgreSQL ni alterar servicios ya en ejecución en el entorno/homelab. Conectarse únicamente mediante variables de entorno (`DATABASE_URL` / `PG*`) usando un esquema o base de datos dedicada dentro de la instancia existente.
5. **Seguridad de credenciales de portales:** NUNCA almacenar contraseñas en texto plano en la base de datos, código o repositorios. La tabla `cuentas_portales` solo guarda: portal, usuario/email, método de acceso (`PASSWORD`, `GOOGLE_OAUTH`, `GITHUB_OAUTH`, `MAGIC_LINK`), URL de login, notas y referencia al gestor externo (ej. `"Bitwarden - InfoJobs"`).
6. **Filtros configurables por categorías y exclusiones fijas:**
   - **Excluir siempre (regla fija):** solo los portales/dominios de la lista negra, incluidos sus subdominios. La lista vive en la tabla `dominios_bloqueados` (de inicio `jobleads.com` y `trabajo.org`, que cubre `es.trabajo.org`) y se edita o activa/desactiva desde la aplicación, sin tocar código.
   - **Ventas en frío** (`cold calling`, puerta a puerta, televenta): NO se excluyen. Se guardan con `es_venta_en_frio = true` para poder filtrarlas o mostrarlas desde el dashboard.
   - **Categorías activables desde el sistema/dashboard:** `DEV`, `IT`, `MOD_OPS`, `CALL_CENTER` (atención al cliente / soporte telefónico entrante o mixto, excluyendo ventas en frío) y `BACK_OFFICE` (administrativo / back office / entrada de datos / moderación de contenido). `MOD_OPS` es solo OSINT / fraude / investigaciones de trust & safety (nombre visible "OSINT / Fraude") y sigue usando `CV_ModOps_*`. Si un anuncio pide atención telefónica, aunque sea mixta, su categoría es `CALL_CENTER`. El motor de búsqueda y la cola de revisión solo procesan o muestran las categorías marcadas como `activa = true` en `categorias_config`.
   - **Ubicación prioritaria:** presencial/híbrida en Barcelona o 100 % remoto en España. El remoto desde otros países (LATAM, EE. UU., Alemania…) no se descarta: es `REMOTO_INTERNACIONAL`.
7. **Cero datos inventados:** Si una oferta no especifica salario, horas semanales, tipo de contrato o nivel, guardar `NULL` o `'NO_ESPECIFICADO'`. Nunca estimar ni fabricar cifras como si fueran reales.
8. **Stack preferido:** Priorizar Java (Spring Boot / Maven) y SQL (PostgreSQL) en backend, y HTML/CSS/JS limpio (o plantilla ligera) para el dashboard. Evitar introducir dependencias innecesarias.

## 3. Modelo de Datos (PostgreSQL)
### Tabla `ofertas`
- `id` (SERIAL / UUID PK)
- `url_oferta` (TEXT UNIQUE NOT NULL)
- `portal_origen` (VARCHAR NOT NULL) — ej. LinkedIn, InfoJobs, Tecnoempleo, Indeed, WebEmpresa
- `canal_envio` (VARCHAR NOT NULL) — `PORTAL_INTERNO`, `ATS_EXTERNO`, `EMAIL_DIRECTO`, `FORMULARIO_WEB`
- `url_aplicacion` (TEXT)
- `cuenta_portal_id` (INT FK -> `cuentas_portales.id`, nullable)
- `empresa` (VARCHAR NOT NULL)
- `titulo_puesto` (VARCHAR NOT NULL)
- `perfil_asignado` (VARCHAR NOT NULL) — `DEV`, `IT`, `MOD_OPS`, `CALL_CENTER`, `BACK_OFFICE`, `EXPLORAR`
- `idioma` (VARCHAR(5) NOT NULL) — `ES`, `EN`, `CA` (las ofertas en catalán usan el CV en español)
- `cv_archivo` (VARCHAR NOT NULL) — nombre exacto del PDF que corresponde a perfil + idioma
- `modalidad` (VARCHAR NOT NULL) — `BARCELONA_PRESENCIAL`, `BARCELONA_HIBRIDO`, `REMOTO_ESPANA`, `REMOTO_INTERNACIONAL`, `OTRA`
- `ubicacion` (VARCHAR)
- `nivel` (VARCHAR NOT NULL) — `JUNIOR`, `ENTRY_LEVEL`, `MID`, `SENIOR`, `NO_ESPECIFICADO`
- `horas_semanales` (NUMERIC(4,1), nullable) — ej. 40.0, 37.5, 30.0
- `tipo_jornada` (VARCHAR NOT NULL) — `COMPLETA`, `PARCIAL`, `INTENSIVA`, `TURNOS`, `NO_ESPECIFICADA`
- `tipo_contrato` (VARCHAR NOT NULL) — `INDEFINIDO`, `FIJO_DISCONTINUO`, `TEMPORAL`, `FORMATIVO`, `PRACTICAS_CURRICULARES`, `AUTONOMO_B2B`, `NO_ESPECIFICADO`
- `salario_min` (NUMERIC(10,2), nullable)
- `salario_max` (NUMERIC(10,2), nullable)
- `moneda` (VARCHAR(10) DEFAULT 'EUR')
- `salario_explicito` (BOOLEAN NOT NULL DEFAULT FALSE)
- `salario_periodo_origen` (VARCHAR(10), nullable) — `ANUAL` o `MENSUAL` (los mensuales se guardan anualizados ×12); NULL si no hay salario
- `tecnologias` (TEXT[]) — array de tecnologías/herramientas detectadas
- `score_compatibilidad` (INT NOT NULL CHECK (score_compatibilidad BETWEEN 0 AND 100))
- `desglose_score` (JSONB NOT NULL)
- `probabilidad_llamada` (VARCHAR NOT NULL) — `ALTA`, `MEDIA`, `BAJA`
- `borrador_presentacion` (TEXT)
- `estado` (VARCHAR NOT NULL DEFAULT 'DETECTADA') — `DETECTADA`, `LISTA_PARA_REVISAR`, `APLICADA`, `PRUEBA_TECNICA`, `ENTREVISTA`, `OFERTA`, `CONTRATADO`, `DESCARTADA` (la descarta Samuel), `RECHAZADA` (la empresa le descarta, desde 2026-12-19), `CADUCADA` (la oferta o su página ya no existen)
- `motivo_descarte` (TEXT, nullable) — se usa al pasar a `DESCARTADA` o `RECHAZADA`
- `fecha_publicacion` (DATE, nullable)
- `fecha_deteccion` (TIMESTAMP NOT NULL DEFAULT NOW())
- `fecha_aplicacion` (TIMESTAMP, nullable)
- `notas_usuario` (TEXT, nullable)
- `es_venta_en_frio` (BOOLEAN NOT NULL DEFAULT FALSE) — marca filtrable, no excluye
- `hash_dedup` (CHAR(32), generada) — md5 de `empresa|titulo|portal` normalizados, UNIQUE
- `importada_de_hoja` (BOOLEAN NOT NULL DEFAULT FALSE) — vino de la hoja diaria de Samuel; el dashboard puede ocultarlas o mostrar solo estas

### Tabla `cuentas_portales`
- `id` (SERIAL PK)
- `portal` (VARCHAR UNIQUE NOT NULL)
- `usuario_email` (VARCHAR NOT NULL)
- `metodo_acceso` (VARCHAR NOT NULL) — `PASSWORD`, `GOOGLE_OAUTH`, `GITHUB_OAUTH`, `MAGIC_LINK`
- `url_login` (TEXT NOT NULL)
- `referencia_gestor_claves` (VARCHAR NOT NULL) — ej. "Bitwarden - InfoJobs"
- `notas` (TEXT, nullable)
- `actualizado_en` (TIMESTAMP NOT NULL DEFAULT NOW())

### Tabla `historial_estados`
- `id` (SERIAL PK)
- `oferta_id` (INT FK -> `ofertas.id` ON DELETE RESTRICT)
- `estado_anterior` (VARCHAR)
- `estado_nuevo` (VARCHAR NOT NULL)
- `cambiado_en` (TIMESTAMP NOT NULL DEFAULT NOW())
- `comentario` (TEXT, nullable)

### Tabla `dominios_bloqueados`
- `id` (SERIAL PK)
- `dominio` (VARCHAR UNIQUE NOT NULL) — solo el dominio en minúsculas, sin `www.` (bloquea también subdominios)
- `motivo` (TEXT, nullable)
- `activo` (BOOLEAN NOT NULL DEFAULT TRUE) — para quitar un dominio se desactiva, no se borra
- `creado_en` / `actualizado_en` (TIMESTAMP NOT NULL DEFAULT NOW())

### Tabla `categorias_config`
- `codigo` (VARCHAR PK) — `DEV`, `IT`, `MOD_OPS`, `CALL_CENTER`, `BACK_OFFICE`, `EXPLORAR`
- `nombre_visible` (VARCHAR NOT NULL)
- `activa` (BOOLEAN NOT NULL DEFAULT TRUE)
- `cv_es_default` (VARCHAR NOT NULL)
- `cv_en_default` (VARCHAR NOT NULL)
- `actualizado_en` (TIMESTAMP NOT NULL DEFAULT NOW())
- De inicio: `DEV`, `IT` y `MOD_OPS` activas; `CALL_CENTER` desactivada. Se puede activar antes de tener su CV (activada el 2026-12-16).
- `BACK_OFFICE` ("Back office y moderación", 2026-12-19): activa desde el principio; incluye la moderación de contenido, que salió de `MOD_OPS`. Excel, Jira y Google Sheets cuentan como herramientas conocidas.
- `MOD_OPS` ("OSINT / Fraude" desde el 2026-12-19): solo OSINT, fraude e investigaciones. Las ofertas de moderación guardadas antes siguen como `MOD_OPS` (no se modifican registros).
- `EXPLORAR` ("Por descubrir", 2026-12-16): puestos alternativos que Samuel elige en su hoja diaria (sus categorías "Alternativos" y "Out of the Box"). Nunca se asigna por palabras clave; el encaje de rol puntúa neutro (15/30).

### Tabla `importaciones_hoja` (2026-12-16)
- Copia exacta de cada hoja diaria (CSV) que Samuel importa: `nombre_archivo`, `contenido`, contadores (`filas`, `nuevas`, `duplicadas`, `descartadas`, `estados_pasados`) e `importado_en`. Solo inserción: UPDATE, DELETE y TRUNCATE están bloqueados.
- La importación pasa cada fila por los mismos filtros y puntuación; la vista previa no guarda nada. Los estados de la hoja (Aplicado, No Existe, Descartado, En proceso) solo se copian a ofertas que siguen pendientes de revisar. La columna de salario de la hoja no se usa (es un promedio calculado): el salario solo sale del texto.

## 4. Fórmula de Compatibilidad (100 puntos)
- **Encaje de rol y tareas (30 pts):** coincidencia con Backend/Java, IT/Sistemas/QA, OSINT/Fraude o Back office y moderación sin tareas excluidas.
- **Tecnologías y herramientas (25 pts):** coincidencia con stack real (Java, SQL, PostgreSQL, Linux, Docker, Git, Maven, Python, herramientas de moderación/análisis).
- **Nivel y experiencia (15 pts):** Junior / sin experiencia previa / 0–2 años.
- **Contrato, jornada y salario (15 pts):** indefinido/formativo, jornada completa (37.5–40h) y salario acorde o condiciones transparentes. El salario de referencia es **orientativo**, no un bloqueo: un salario menor o no publicado resta poco, y menos en puestos junior/entry-level. Los salarios mensuales se anualizan ×12 y se indica en el desglose.
- **Ubicación, modalidad e idioma (15 pts):** Barcelona o 100 % remoto en España (12) > remoto internacional (10) > presencial/híbrido fuera de Barcelona (0), + idioma cubierto por los CVs (3).
- Umbral: si `score_compatibilidad >= 90` y pasa todos los filtros de exclusión, asignar automáticamente estado `LISTA_PARA_REVISAR` y generar borrador de presentación basado estrictamente en el CV asignado.
## 5. Flujo de Trabajo y Control de Fases
- El plan de construcción por etapas está definido en `tasks.md`.
- Ejecuta únicamente una fase por turno cuando el usuario lo indique, verifica que todo compila y pasa pruebas, y **detente** esperando revisión explícita antes de iniciar la siguiente fase.

