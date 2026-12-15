Fase 1: Estructura, esquema SQL y seguridad
"Lee AGENTS.md. Crea únicamente la estructura base del proyecto (Java + Maven), el archivo .env.example (sin tocar contenedores Docker ni bases de datos existentes), el script de migración SQL (schema.sql) con las tablas ofertas, cuentas_portales e historial_estados, y la validación inicial que compruebe que los 6 PDFs existen en ./cvs/. No avances a la Fase 2 hasta que yo revise."

Fase 2: Motor de filtrado, selección de CV y scoring
"Implementa el servicio de filtrado de exclusiones (voz/llamadas, ventas en frío, dominios bloqueados como jobleads.com y trabajo.org), el clasificador de perfil (DEV, IT, MOD_OPS) e idioma (ES, EN) que asigna uno de los 6 PDFs, y el calculador de compatibilidad (0–100) con desglose JSON. Incluye pruebas unitarias JUnit que verifiquen cada filtro, la deduplicación y el umbral ≥ 90 %."

Fase 3: API REST y persistencia idempotente
"Crea los endpoints REST para: (1) registrar ofertas nuevas de forma idempotente sin modificar históricos, (2) listar la cola de revisión ordenada por score, (3) cambiar estado con registro automático en historial_estados (sin permitir borrar filas), y (4) gestionar el directorio de cuentas_portales (sin contraseñas)."

Fase 4: Dashboard analítico y gestión de portales
"Construye la interfaz web del Dashboard conectada a la API con: (1) Cola de Revisión con descarga/vista del CV asignado, horas semanales, tipo de contrato, canal de envío, borrador listo para copiar y botón de confirmación de estado; (2) Analítica de salarios (% visible vs oculto, medias/rangos), contratos y horas semanales; (3) Radar de puestos Junior, probabilidad de llamada y ranking de tecnologías más pedidas; (4) Embudo de conversión y tasa de avance/contratación por empresa y por perfil; (5) Directorio rápido de cuentas de portales; y (6) Sección visual de 'Próximas features' (lectura de respuestas por email, detección de reposts, alertas)."
