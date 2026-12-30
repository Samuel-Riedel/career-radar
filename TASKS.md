Fase 1: Estructura, esquema SQL y seguridad
"Lee AGENTS.md. Crea únicamente la estructura base del proyecto (Java + Maven), el archivo .env.example (sin tocar contenedores Docker ni bases de datos existentes), el script de migración SQL (schema.sql) con las tablas ofertas, cuentas_portales e historial_estados, y la validación inicial que compruebe que los 6 PDFs existen en ./cvs/. No avances a la Fase 2 hasta que yo revise."

Fase 2: Motor de filtrado, selección de CV y scoring
"Implementa el servicio de filtrado de exclusiones (voz/llamadas, ventas en frío, dominios bloqueados como jobleads.com y trabajo.org), el clasificador de perfil (DEV, IT, MOD_OPS) e idioma (ES, EN) que asigna uno de los 6 PDFs, y el calculador de compatibilidad (0–100) con desglose JSON. Incluye pruebas unitarias JUnit que verifiquen cada filtro, la deduplicación y el umbral ≥ 90 %."

Fase 3: API REST y persistencia idempotente
"Crea los endpoints REST para: (1) registrar ofertas nuevas de forma idempotente sin modificar históricos, (2) listar la cola de revisión ordenada por score, (3) cambiar estado con registro automático en historial_estados (sin permitir borrar filas), y (4) gestionar el directorio de cuentas_portales (sin contraseñas)."

Fase 4: Dashboard analítico y gestión de portales
"Construye la interfaz web del Dashboard conectada a la API con: (1) Cola de Revisión con descarga/vista del CV asignado, horas semanales, tipo de contrato, canal de envío, borrador listo para copiar y botón de confirmación de estado; (2) Analítica de salarios (% visible vs oculto, medias/rangos), contratos y horas semanales; (3) Radar de puestos Junior, probabilidad de llamada y ranking de tecnologías más pedidas; (4) Embudo de conversión y tasa de avance/contratación por empresa y por perfil; (5) Directorio rápido de cuentas de portales; y (6) Sección visual de 'Próximas features' (lectura de respuestas por email, detección de reposts, alertas)."

(La Fase 5, búsqueda automática, ya está hecha.)

---

## Usuarios: cada persona con sus datos (plan del 2026-12-20, aún sin empezar)

Objetivo: que otra persona pueda usar Career Radar sin que sus ofertas, estados, CVs, cuentas y búsquedas se mezclen con las de Samuel.
Decisiones de Samuel (2026-12-20): todavía no se sabe si el otro usuario buscará trabajos parecidos o de otro sector, así que primero se separan los datos usando el perfil de Samuel como plantilla y después se hace el perfil configurable. El acceso sigue siendo solo por la red privada: nada se abre a internet.
Como en el resto del proyecto: una fase por turno, pruebas en verde y parada hasta que Samuel la revise.

Fase 6: Inicio de sesión y datos separados por usuario
"Añade usuarios con inicio de sesión y separa todos los datos por usuario, sin borrar ni modificar ningún registro histórico:
(1) Tabla `usuarios` (`id`, `nombre_usuario` UNIQUE, `nombre_visible`, `hash_contrasena` con BCrypt, `es_admin`, `activo`, `creado_en`, `ultimo_acceso`). Nunca se guarda la contraseña en texto plano y un usuario no se borra: se desactiva.
(2) Inicio de sesión con Spring Security: página de login en español, cookie de sesión, cierre de sesión, protección CSRF en las peticiones que cambian datos y bloqueo temporal tras varios intentos fallidos. Toda la API y el dashboard exigen sesión.
(3) El primer usuario (Samuel, admin) se crea con un comando de una sola vez que pide la contraseña sin mostrarla; nunca por el chat ni en `.env`. Después, Samuel crea o desactiva usuarios desde una sección 'Usuarios' de Ajustes que solo ve el admin.
(4) Columna `usuario_id` (FK a `usuarios`) en `ofertas`, `cuentas_portales`, `importaciones_hoja` y `job_sources`, añadida con DEFAULT al id de Samuel para que todo lo que ya existe quede en su usuario sin ejecutar ningún UPDATE. `historial_estados` hereda el usuario a través de `oferta_id`. Las categorías activas pasan a una tabla `categorias_usuario` (copia de la configuración actual para Samuel).
(5) La unicidad pasa a ser por usuario: `(usuario_id, url_oferta)`, `(usuario_id, hash_dedup)`, `(usuario_id, portal)` y `job_sources` con `usuario_id` en su índice. Así la misma oferta puede estar en la lista de dos personas, cada una con su estado, notas y puntuación.
(6) Todas las consultas filtran por el usuario de la sesión: el navegador nunca elige el `usuario_id`, y pedir una oferta, cuenta, hoja o CV de otro usuario responde 404. Las analíticas y el embudo son por usuario.
(7) CVs por usuario en `./cvs/<nombre_usuario>/` (los de Samuel se mueven a `./cvs/samuel/`), con la comprobación al arrancar por usuario.
(8) La búsqueda automática recorre las fuentes de cada usuario y guarda cada oferta en la lista de quien la buscó; si dos usuarios tienen la misma búsqueda, se pide una sola vez a la API para no gastar la cuota gratuita (Adzuna es pequeña). La lista negra de dominios y las claves de las APIs siguen siendo comunes y solo las edita el admin.
(9) Un token de API por usuario para scripts y para Claude (en la base solo se guarda su hash; el token se guarda fuera del repositorio).
En esta fase la puntuación, las categorías y las tecnologías siguen siendo las de Samuel para todos. Pruebas: el usuario B no ve ni cambia nada del usuario A (ofertas, historial, cuentas, hojas, CVs, búsquedas, analíticas), y las puntuaciones de Samuel no cambian. Actualiza el modelo de datos y las reglas 3 y 5 de `CLAUDE.md`, el README y los manuales `career-radar-ES/EN` (cómo entrar, crear usuarios y qué hacer si se olvida una contraseña). Haz una copia de la base antes de aplicar el esquema en el servidor."

Fase 7: Perfil configurable por usuario
"Pasa a la base de datos lo que hoy está fijo en `PerfilCandidato` para que cada usuario tenga su perfil, editable desde una sección 'Mi perfil' del dashboard: tecnologías que domina (comunes y por categoría), salario de referencia orientativo, ciudad o zona prioritaria e idiomas que cubren sus CVs. La puntuación usa el perfil del usuario de cada oferta. El perfil de Samuel se copia tal cual, con una prueba que compruebe que todas sus puntuaciones salen idénticas antes y después. Las búsquedas (`job_sources`) ya son por usuario desde la Fase 6: aquí solo se revisa que cada uno pueda añadir las suyas desde el dashboard."

Fase 8 (solo si alguien busca trabajo en otro sector): categorías propias por usuario
"Permite que cada usuario defina sus propias categorías (nombre, palabras clave para clasificar y sus PDFs de CV en ES y EN) en lugar de las fijas `DEV`, `IT`, `MOD_OPS`, `CALL_CENTER`, `BACK_OFFICE` y `EXPLORAR`. Mueve las palabras clave del clasificador a la base de datos y amplía los CHECK de categoría y CV para los usuarios nuevos sin tocar los registros que ya existen. Las categorías de Samuel y sus puntuaciones no cambian."
