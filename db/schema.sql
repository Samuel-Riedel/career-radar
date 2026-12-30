-- =============================================================================
-- career-radar · Esquema inicial (Fase 1)
-- PostgreSQL 16 · Se aplica A MANO sobre una base/esquema dedicado de la
-- instancia existente (homelab-postgres). No crea bases, roles ni contenedores.
--
--   psql "$DATABASE_URL_PSQL" -v ON_ERROR_STOP=1 -f db/schema.sql
--
-- Idempotente: se puede ejecutar varias veces sin borrar ni alterar datos.
-- =============================================================================

BEGIN;

CREATE SCHEMA IF NOT EXISTS career_radar;
SET search_path TO career_radar;

-- -----------------------------------------------------------------------------
-- cuentas_portales: directorio de cuentas. SIN contraseñas: solo la referencia
-- al gestor externo (ej. "Bitwarden - InfoJobs").
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS cuentas_portales (
    id                        SERIAL       PRIMARY KEY,
    portal                    VARCHAR(100) NOT NULL UNIQUE,
    usuario_email             VARCHAR(255) NOT NULL,
    metodo_acceso             VARCHAR(20)  NOT NULL
        CONSTRAINT chk_cuentas_metodo_acceso
        CHECK (metodo_acceso IN ('PASSWORD', 'GOOGLE_OAUTH', 'GITHUB_OAUTH', 'MAGIC_LINK')),
    url_login                 TEXT         NOT NULL,
    referencia_gestor_claves  VARCHAR(255) NOT NULL
        CONSTRAINT chk_cuentas_referencia_no_vacia CHECK (btrim(referencia_gestor_claves) <> ''),
    notas                     TEXT,
    actualizado_en            TIMESTAMP    NOT NULL DEFAULT NOW()
);

-- -----------------------------------------------------------------------------
-- dominios_bloqueados: lista negra editable desde la aplicación (sin tocar Java).
-- Bloquea también los subdominios (trabajo.org bloquea es.trabajo.org).
-- Para "quitar" un dominio se pone activo = false (así queda constancia).
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS dominios_bloqueados (
    id              SERIAL        PRIMARY KEY,
    dominio         VARCHAR(253)  NOT NULL UNIQUE
        -- Solo el dominio, en minúsculas: sin https://, sin www., sin rutas.
        CONSTRAINT chk_dominios_formato
        CHECK (dominio ~ '^([a-z0-9]([a-z0-9-]*[a-z0-9])?\.)+[a-z]{2,}$' AND dominio NOT LIKE 'www.%'),
    motivo          TEXT,
    activo          BOOLEAN       NOT NULL DEFAULT TRUE,
    creado_en       TIMESTAMP     NOT NULL DEFAULT NOW(),
    actualizado_en  TIMESTAMP     NOT NULL DEFAULT NOW()
);

-- Dominios de partida (CLAUDE.md, regla 6). ON CONFLICT: no toca filas ya editadas.
INSERT INTO dominios_bloqueados (dominio, motivo) VALUES
    ('jobleads.com', 'Agregador bloqueado (CLAUDE.md, regla 6)'),
    ('trabajo.org',  'Agregador bloqueado, incluye es.trabajo.org (CLAUDE.md, regla 6)')
ON CONFLICT (dominio) DO NOTHING;

-- -----------------------------------------------------------------------------
-- categorias_config: qué categorías se procesan y qué CV usa cada una.
-- Se activa/desactiva desde la aplicación (columna activa), sin tocar Java.
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS categorias_config (
    codigo          VARCHAR(20)   PRIMARY KEY
        CONSTRAINT chk_categorias_codigo CHECK (codigo IN ('DEV', 'IT', 'MOD_OPS', 'CALL_CENTER', 'BACK_OFFICE', 'EXPLORAR')),
    nombre_visible  VARCHAR(100)  NOT NULL,
    activa          BOOLEAN       NOT NULL DEFAULT TRUE,
    cv_es_default   VARCHAR(50)   NOT NULL,
    cv_en_default   VARCHAR(50)   NOT NULL,
    actualizado_en  TIMESTAMP     NOT NULL DEFAULT NOW(),
    -- Cada categoría usa SUS CVs (mismos nombres que en ofertas.chk_ofertas_cv_coherente).
    CONSTRAINT chk_categorias_cv CHECK (
        (codigo, cv_es_default, cv_en_default) IN (
            ('DEV',         'CV_Dev_ES.pdf',        'CV_Dev_EN.pdf'),
            ('IT',          'CV_IT_ES.pdf',         'CV_IT_EN.pdf'),
            ('MOD_OPS',     'CV_ModOps_ES.pdf',     'CV_ModOps_EN.pdf'),
            ('CALL_CENTER', 'CV_CallCenter_ES.pdf', 'CV_CallCenter_EN.pdf'),
            ('BACK_OFFICE', 'CV_BackOffice_ES.pdf', 'CV_BackOffice_EN.pdf'),
            ('EXPLORAR',    'CV_Explorar_ES.pdf',   'CV_Explorar_EN.pdf')
        )
    )
);

-- CALL_CENTER empieza desactivada: su CV aún no existe. ON CONFLICT: no toca filas ya editadas.
INSERT INTO categorias_config (codigo, nombre_visible, activa, cv_es_default, cv_en_default) VALUES
    ('DEV',         'Desarrollo (Backend/Java)',               TRUE,  'CV_Dev_ES.pdf',        'CV_Dev_EN.pdf'),
    ('IT',          'IT / Sistemas / QA',                      TRUE,  'CV_IT_ES.pdf',         'CV_IT_EN.pdf'),
    ('MOD_OPS',     'OSINT / Fraude',                          TRUE,  'CV_ModOps_ES.pdf',     'CV_ModOps_EN.pdf'),
    ('CALL_CENTER', 'Atención al cliente / soporte telefónico', FALSE, 'CV_CallCenter_ES.pdf', 'CV_CallCenter_EN.pdf')
ON CONFLICT (codigo) DO NOTHING;

-- -----------------------------------------------------------------------------
-- ofertas
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS ofertas (
    id                     SERIAL        PRIMARY KEY,
    url_oferta             TEXT          NOT NULL UNIQUE,
    portal_origen          VARCHAR(100)  NOT NULL,
    canal_envio            VARCHAR(20)   NOT NULL
        CONSTRAINT chk_ofertas_canal_envio
        CHECK (canal_envio IN ('PORTAL_INTERNO', 'ATS_EXTERNO', 'EMAIL_DIRECTO', 'FORMULARIO_WEB')),
    url_aplicacion         TEXT,
    cuenta_portal_id       INT
        REFERENCES cuentas_portales (id) ON DELETE RESTRICT,
    empresa                VARCHAR(255)  NOT NULL,
    titulo_puesto          VARCHAR(255)  NOT NULL,
    perfil_asignado        VARCHAR(20)   NOT NULL
        CONSTRAINT chk_ofertas_perfil CHECK (perfil_asignado IN ('DEV', 'IT', 'MOD_OPS', 'CALL_CENTER', 'BACK_OFFICE', 'EXPLORAR')),
    idioma                 VARCHAR(5)    NOT NULL
        CONSTRAINT chk_ofertas_idioma CHECK (idioma IN ('ES', 'EN', 'CA')),
    cv_archivo             VARCHAR(50)   NOT NULL,
    modalidad              VARCHAR(25)   NOT NULL
        CONSTRAINT chk_ofertas_modalidad
        CHECK (modalidad IN ('BARCELONA_PRESENCIAL', 'BARCELONA_HIBRIDO', 'CIUDAD_PRESENCIAL', 'CIUDAD_HIBRIDO',
                             'REMOTO_ESPANA', 'REMOTO_INTERNACIONAL', 'OTRA')),
    ubicacion              VARCHAR(255),
    nivel                  VARCHAR(20)   NOT NULL DEFAULT 'NO_ESPECIFICADO'
        CONSTRAINT chk_ofertas_nivel
        CHECK (nivel IN ('JUNIOR', 'ENTRY_LEVEL', 'MID', 'SENIOR', 'NO_ESPECIFICADO')),
    horas_semanales        NUMERIC(4,1)
        CONSTRAINT chk_ofertas_horas CHECK (horas_semanales > 0 AND horas_semanales <= 60),
    tipo_jornada           VARCHAR(20)   NOT NULL DEFAULT 'NO_ESPECIFICADA'
        CONSTRAINT chk_ofertas_jornada
        CHECK (tipo_jornada IN ('COMPLETA', 'PARCIAL', 'INTENSIVA', 'TURNOS', 'NO_ESPECIFICADA')),
    tipo_contrato          VARCHAR(25)   NOT NULL DEFAULT 'NO_ESPECIFICADO'
        CONSTRAINT chk_ofertas_contrato
        CHECK (tipo_contrato IN ('INDEFINIDO', 'FIJO_DISCONTINUO', 'TEMPORAL', 'FORMATIVO',
                                 'PRACTICAS_CURRICULARES', 'AUTONOMO_B2B', 'NO_ESPECIFICADO')),
    salario_min            NUMERIC(10,2)
        CONSTRAINT chk_ofertas_salario_min CHECK (salario_min >= 0),
    salario_max            NUMERIC(10,2)
        CONSTRAINT chk_ofertas_salario_max CHECK (salario_max >= 0),
    moneda                 VARCHAR(10)   DEFAULT 'EUR',
    salario_explicito      BOOLEAN       NOT NULL DEFAULT FALSE,
    -- Cómo venía el salario: ANUAL, o MENSUAL (guardado anualizado x 12). NULL si no hay salario.
    salario_periodo_origen VARCHAR(10)
        CONSTRAINT chk_ofertas_salario_periodo CHECK (salario_periodo_origen IN ('ANUAL', 'MENSUAL')),
    tecnologias            TEXT[],
    score_compatibilidad   INT           NOT NULL
        CONSTRAINT chk_ofertas_score CHECK (score_compatibilidad BETWEEN 0 AND 100),
    desglose_score         JSONB         NOT NULL
        CONSTRAINT chk_ofertas_desglose_objeto CHECK (jsonb_typeof(desglose_score) = 'object'),
    probabilidad_llamada   VARCHAR(10)   NOT NULL
        CONSTRAINT chk_ofertas_probabilidad CHECK (probabilidad_llamada IN ('ALTA', 'MEDIA', 'BAJA')),
    borrador_presentacion  TEXT,
    estado                 VARCHAR(25)   NOT NULL DEFAULT 'DETECTADA'
        CONSTRAINT chk_ofertas_estado
        CHECK (estado IN ('DETECTADA', 'LISTA_PARA_REVISAR', 'APLICADA', 'PRUEBA_TECNICA',
                          'ENTREVISTA', 'OFERTA', 'CONTRATADO', 'DESCARTADA', 'RECHAZADA', 'CADUCADA')),
    motivo_descarte        TEXT,
    fecha_publicacion      DATE,
    fecha_deteccion        TIMESTAMP     NOT NULL DEFAULT NOW(),
    fecha_aplicacion       TIMESTAMP,
    notas_usuario          TEXT,
    -- Ventas en frío / puerta a puerta / televenta: NO se excluyen, se marcan para filtrarlas.
    es_venta_en_frio       BOOLEAN       NOT NULL DEFAULT FALSE,

    -- Deduplicación por hash normalizado de empresa + título + portal
    -- (espacios colapsados, recortado y en minúsculas). Lo calcula PostgreSQL;
    -- ClaveDeduplicacion.hash() en Java hace exactamente lo mismo.
    hash_dedup             CHAR(32)      GENERATED ALWAYS AS (
        md5(
            lower(btrim(regexp_replace(empresa,       '\s+', ' ', 'g'))) || '|' ||
            lower(btrim(regexp_replace(titulo_puesto, '\s+', ' ', 'g'))) || '|' ||
            lower(btrim(regexp_replace(portal_origen, '\s+', ' ', 'g')))
        )
    ) STORED,

    -- Regla 2: solo uno de los PDFs estáticos, y el que corresponde a perfil + idioma.
    CONSTRAINT chk_ofertas_cv_coherente CHECK (
        (perfil_asignado, idioma, cv_archivo) IN (
            ('DEV',         'ES', 'CV_Dev_ES.pdf'),
            ('DEV',         'EN', 'CV_Dev_EN.pdf'),
            ('IT',          'ES', 'CV_IT_ES.pdf'),
            ('IT',          'EN', 'CV_IT_EN.pdf'),
            ('MOD_OPS',     'ES', 'CV_ModOps_ES.pdf'),
            ('MOD_OPS',     'EN', 'CV_ModOps_EN.pdf'),
            ('CALL_CENTER', 'ES', 'CV_CallCenter_ES.pdf'),
            ('CALL_CENTER', 'EN', 'CV_CallCenter_EN.pdf'),
            -- Catalan offers use the Spanish CV.
            ('DEV',         'CA', 'CV_Dev_ES.pdf'),
            ('IT',          'CA', 'CV_IT_ES.pdf'),
            ('MOD_OPS',     'CA', 'CV_ModOps_ES.pdf'),
            ('CALL_CENTER', 'CA', 'CV_CallCenter_ES.pdf'),
            ('BACK_OFFICE', 'ES', 'CV_BackOffice_ES.pdf'),
            ('BACK_OFFICE', 'EN', 'CV_BackOffice_EN.pdf'),
            ('BACK_OFFICE', 'CA', 'CV_BackOffice_ES.pdf'),
            ('EXPLORAR',    'ES', 'CV_Explorar_ES.pdf'),
            ('EXPLORAR',    'EN', 'CV_Explorar_EN.pdf'),
            ('EXPLORAR',    'CA', 'CV_Explorar_ES.pdf')
        )
    ),
    -- Regla 7: sin salario explícito en la oferta no se guardan cifras.
    CONSTRAINT chk_ofertas_salario_sin_inventar CHECK (
        salario_explicito OR (salario_min IS NULL AND salario_max IS NULL)
    ),
    CONSTRAINT chk_ofertas_salario_periodo_coherente CHECK (
        salario_explicito = (salario_periodo_origen IS NOT NULL)
    ),
    CONSTRAINT chk_ofertas_salario_rango CHECK (
        salario_min IS NULL OR salario_max IS NULL OR salario_min <= salario_max
    ),
    -- Umbral: LISTA_PARA_REVISAR solo con score >= 90.
    CONSTRAINT chk_ofertas_lista_requiere_90 CHECK (
        estado <> 'LISTA_PARA_REVISAR' OR score_compatibilidad >= 90
    ),
    CONSTRAINT uq_ofertas_hash_dedup UNIQUE (hash_dedup)
);

CREATE INDEX IF NOT EXISTS idx_ofertas_estado_score
    ON ofertas (estado, score_compatibilidad DESC);
CREATE INDEX IF NOT EXISTS idx_ofertas_perfil ON ofertas (perfil_asignado);
CREATE INDEX IF NOT EXISTS idx_ofertas_venta_en_frio ON ofertas (es_venta_en_frio);
CREATE INDEX IF NOT EXISTS idx_ofertas_fecha_deteccion ON ofertas (fecha_deteccion DESC);

-- -----------------------------------------------------------------------------
-- historial_estados: registro de solo inserción.
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS historial_estados (
    id               SERIAL       PRIMARY KEY,
    oferta_id        INT          NOT NULL REFERENCES ofertas (id) ON DELETE RESTRICT,
    estado_anterior  VARCHAR(25),
    estado_nuevo     VARCHAR(25)  NOT NULL
        CONSTRAINT chk_historial_estado_nuevo
        CHECK (estado_nuevo IN ('DETECTADA', 'LISTA_PARA_REVISAR', 'APLICADA', 'PRUEBA_TECNICA',
                                'ENTREVISTA', 'OFERTA', 'CONTRATADO', 'DESCARTADA', 'RECHAZADA', 'CADUCADA')),
    cambiado_en      TIMESTAMP    NOT NULL DEFAULT NOW(),
    comentario       TEXT
);

CREATE INDEX IF NOT EXISTS idx_historial_oferta ON historial_estados (oferta_id, cambiado_en);

-- -----------------------------------------------------------------------------
-- Idioma CA (2026-12-16): ofertas en catalán, con el CV en español.
-- En bases creadas antes, amplía los CHECK (idempotente; no toca filas).
-- -----------------------------------------------------------------------------
ALTER TABLE ofertas DROP CONSTRAINT IF EXISTS chk_ofertas_idioma;
ALTER TABLE ofertas ADD CONSTRAINT chk_ofertas_idioma CHECK (idioma IN ('ES', 'EN', 'CA'));
ALTER TABLE ofertas DROP CONSTRAINT IF EXISTS chk_ofertas_cv_coherente;
ALTER TABLE ofertas ADD CONSTRAINT chk_ofertas_cv_coherente CHECK (
    (perfil_asignado, idioma, cv_archivo) IN (
        ('DEV',         'ES', 'CV_Dev_ES.pdf'),
        ('DEV',         'EN', 'CV_Dev_EN.pdf'),
        ('IT',          'ES', 'CV_IT_ES.pdf'),
        ('IT',          'EN', 'CV_IT_EN.pdf'),
        ('MOD_OPS',     'ES', 'CV_ModOps_ES.pdf'),
        ('MOD_OPS',     'EN', 'CV_ModOps_EN.pdf'),
        ('CALL_CENTER', 'ES', 'CV_CallCenter_ES.pdf'),
        ('CALL_CENTER', 'EN', 'CV_CallCenter_EN.pdf'),
        ('DEV',         'CA', 'CV_Dev_ES.pdf'),
        ('IT',          'CA', 'CV_IT_ES.pdf'),
        ('MOD_OPS',     'CA', 'CV_ModOps_ES.pdf'),
        ('CALL_CENTER', 'CA', 'CV_CallCenter_ES.pdf'),
        ('BACK_OFFICE', 'ES', 'CV_BackOffice_ES.pdf'),
        ('BACK_OFFICE', 'EN', 'CV_BackOffice_EN.pdf'),
        ('BACK_OFFICE', 'CA', 'CV_BackOffice_ES.pdf'),
        ('EXPLORAR',    'ES', 'CV_Explorar_ES.pdf'),
        ('EXPLORAR',    'EN', 'CV_Explorar_EN.pdf'),
        ('EXPLORAR',    'CA', 'CV_Explorar_ES.pdf')
    )
);

-- -----------------------------------------------------------------------------
-- Category EXPLORAR and Samuel's daily sheet (2026-12-16).
-- EXPLORAR: alternative jobs Samuel picks in his sheet; its CVs will be added by him.
-- Idempotent: widens the CHECKs, adds the column and the table; no row is changed.
-- -----------------------------------------------------------------------------
ALTER TABLE categorias_config DROP CONSTRAINT IF EXISTS chk_categorias_codigo;
ALTER TABLE categorias_config ADD CONSTRAINT chk_categorias_codigo
    CHECK (codigo IN ('DEV', 'IT', 'MOD_OPS', 'CALL_CENTER', 'BACK_OFFICE', 'EXPLORAR'));
ALTER TABLE categorias_config DROP CONSTRAINT IF EXISTS chk_categorias_cv;
ALTER TABLE categorias_config ADD CONSTRAINT chk_categorias_cv CHECK (
    (codigo, cv_es_default, cv_en_default) IN (
        ('DEV',         'CV_Dev_ES.pdf',        'CV_Dev_EN.pdf'),
        ('IT',          'CV_IT_ES.pdf',         'CV_IT_EN.pdf'),
        ('MOD_OPS',     'CV_ModOps_ES.pdf',     'CV_ModOps_EN.pdf'),
        ('CALL_CENTER', 'CV_CallCenter_ES.pdf', 'CV_CallCenter_EN.pdf'),
        ('BACK_OFFICE', 'CV_BackOffice_ES.pdf', 'CV_BackOffice_EN.pdf'),
        ('EXPLORAR',    'CV_Explorar_ES.pdf',   'CV_Explorar_EN.pdf')
    )
);
INSERT INTO categorias_config (codigo, nombre_visible, activa, cv_es_default, cv_en_default) VALUES
    ('EXPLORAR', 'Por descubrir (puestos alternativos)', TRUE, 'CV_Explorar_ES.pdf', 'CV_Explorar_EN.pdf')
ON CONFLICT (codigo) DO NOTHING;

-- Category BACK_OFFICE (2026-12-19): administrative back office, data entry and content moderation.
-- Content moderation left MOD_OPS, which is now OSINT / fraud only (Samuel's decision).
-- Offers already saved keep their category (records are never changed); only the visible names change.
INSERT INTO categorias_config (codigo, nombre_visible, activa, cv_es_default, cv_en_default) VALUES
    ('BACK_OFFICE', 'Back office y moderación', TRUE, 'CV_BackOffice_ES.pdf', 'CV_BackOffice_EN.pdf')
ON CONFLICT (codigo) DO NOTHING;
UPDATE categorias_config SET nombre_visible = 'Back office y moderación', actualizado_en = NOW()
    WHERE codigo = 'BACK_OFFICE' AND nombre_visible = 'Administrativo / Back office';
UPDATE categorias_config SET nombre_visible = 'OSINT / Fraude', actualizado_en = NOW()
    WHERE codigo = 'MOD_OPS' AND nombre_visible = 'Moderación / OSINT';

ALTER TABLE ofertas DROP CONSTRAINT IF EXISTS chk_ofertas_perfil;
ALTER TABLE ofertas ADD CONSTRAINT chk_ofertas_perfil
    CHECK (perfil_asignado IN ('DEV', 'IT', 'MOD_OPS', 'CALL_CENTER', 'BACK_OFFICE', 'EXPLORAR'));

-- Offers that came from Samuel's sheet, so the dashboard can hide or show them with one button.
ALTER TABLE ofertas ADD COLUMN IF NOT EXISTS importada_de_hoja BOOLEAN NOT NULL DEFAULT FALSE;
CREATE INDEX IF NOT EXISTS idx_ofertas_importada_de_hoja ON ofertas (importada_de_hoja);

-- A copy of every sheet file Samuel imports, exactly as uploaded (the daily offline copy).
-- Insert-only: rows are never changed or deleted.
CREATE TABLE IF NOT EXISTS importaciones_hoja (
    id              SERIAL        PRIMARY KEY,
    nombre_archivo  VARCHAR(255)  NOT NULL,
    contenido       TEXT          NOT NULL,
    filas           INT           NOT NULL,
    nuevas          INT           NOT NULL,
    duplicadas      INT           NOT NULL,
    descartadas     INT           NOT NULL,
    estados_pasados INT           NOT NULL,
    importado_en    TIMESTAMP     NOT NULL DEFAULT NOW()
);

-- -----------------------------------------------------------------------------
-- Estado CADUCADA (2026-12-15): la oferta o su página ya no existen.
-- Estado RECHAZADA (2026-12-19): the company turned Samuel down (DESCARTADA = he dropped it himself).
-- En bases creadas antes, amplía los CHECK de estado (idempotente; no toca filas).
-- -----------------------------------------------------------------------------
ALTER TABLE ofertas DROP CONSTRAINT IF EXISTS chk_ofertas_estado;
ALTER TABLE ofertas ADD CONSTRAINT chk_ofertas_estado
    CHECK (estado IN ('DETECTADA', 'LISTA_PARA_REVISAR', 'APLICADA', 'PRUEBA_TECNICA',
                      'ENTREVISTA', 'OFERTA', 'CONTRATADO', 'DESCARTADA', 'RECHAZADA', 'CADUCADA'));
ALTER TABLE historial_estados DROP CONSTRAINT IF EXISTS chk_historial_estado_nuevo;
ALTER TABLE historial_estados ADD CONSTRAINT chk_historial_estado_nuevo
    CHECK (estado_nuevo IN ('DETECTADA', 'LISTA_PARA_REVISAR', 'APLICADA', 'PRUEBA_TECNICA',
                            'ENTREVISTA', 'OFERTA', 'CONTRATADO', 'DESCARTADA', 'RECHAZADA', 'CADUCADA'));

-- -----------------------------------------------------------------------------
-- Regla 3 (cero borrado): la base de datos rechaza DELETE en ofertas e
-- historial_estados, y UPDATE en historial_estados, venga de donde venga.
-- -----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION fn_bloquear_modificacion_historica()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'career-radar: % en % no está permitido (registros históricos inmutables)',
        TG_OP, TG_TABLE_NAME
        USING ERRCODE = 'restrict_violation';
END;
$$;

DROP TRIGGER IF EXISTS trg_ofertas_sin_borrado ON ofertas;
CREATE TRIGGER trg_ofertas_sin_borrado
    BEFORE DELETE ON ofertas
    FOR EACH ROW EXECUTE FUNCTION fn_bloquear_modificacion_historica();

DROP TRIGGER IF EXISTS trg_ofertas_sin_truncate ON ofertas;
CREATE TRIGGER trg_ofertas_sin_truncate
    BEFORE TRUNCATE ON ofertas
    FOR EACH STATEMENT EXECUTE FUNCTION fn_bloquear_modificacion_historica();

DROP TRIGGER IF EXISTS trg_historial_inmutable ON historial_estados;
CREATE TRIGGER trg_historial_inmutable
    BEFORE UPDATE OR DELETE ON historial_estados
    FOR EACH ROW EXECUTE FUNCTION fn_bloquear_modificacion_historica();

DROP TRIGGER IF EXISTS trg_historial_sin_truncate ON historial_estados;
CREATE TRIGGER trg_historial_sin_truncate
    BEFORE TRUNCATE ON historial_estados
    FOR EACH STATEMENT EXECUTE FUNCTION fn_bloquear_modificacion_historica();

-- The copies of Samuel's sheets are kept as uploaded: no UPDATE, DELETE or TRUNCATE.
DROP TRIGGER IF EXISTS trg_importaciones_hoja_inmutable ON importaciones_hoja;
CREATE TRIGGER trg_importaciones_hoja_inmutable
    BEFORE UPDATE OR DELETE ON importaciones_hoja
    FOR EACH ROW EXECUTE FUNCTION fn_bloquear_modificacion_historica();

DROP TRIGGER IF EXISTS trg_importaciones_hoja_sin_truncate ON importaciones_hoja;
CREATE TRIGGER trg_importaciones_hoja_sin_truncate
    BEFORE TRUNCATE ON importaciones_hoja
    FOR EACH STATEMENT EXECUTE FUNCTION fn_bloquear_modificacion_historica();

-- -----------------------------------------------------------------------------
-- usuarios (Phase 6.1, 2026-12-29): who can sign in to the dashboard.
-- Only hashes are stored: BCrypt for the password, SHA-256 for the API token.
-- A user is never deleted, only deactivated (activo = FALSE).
-- The first admin is created on the server with --crear-admin=<name> (see AdminCli).
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS usuarios (
    id               SERIAL        PRIMARY KEY,
    -- Lowercase, no spaces, no '/': safe as a folder name (Stage 2 keeps each user's CVs in cvs/<name>/).
    nombre_usuario   VARCHAR(50)   NOT NULL UNIQUE
        CONSTRAINT chk_usuarios_nombre_formato CHECK (nombre_usuario ~ '^[a-z0-9][a-z0-9._-]{1,49}$'),
    nombre_visible   VARCHAR(100)  NOT NULL
        CONSTRAINT chk_usuarios_nombre_visible CHECK (btrim(nombre_visible) <> ''),
    -- Rejects plain text saved by mistake.
    hash_contrasena  VARCHAR(100)  NOT NULL
        CONSTRAINT chk_usuarios_hash_bcrypt CHECK (hash_contrasena ~ '^\$2[aby]\$\d{2}\$.{53}$'),
    -- Rejects the token itself (cr_...) saved by mistake instead of its hash.
    hash_token_api   CHAR(64)      UNIQUE
        CONSTRAINT chk_usuarios_token_sha256 CHECK (hash_token_api ~ '^[0-9a-f]{64}$'),
    token_creado_en  TIMESTAMP,
    es_admin         BOOLEAN       NOT NULL DEFAULT FALSE,
    activo           BOOLEAN       NOT NULL DEFAULT TRUE,
    creado_en        TIMESTAMP     NOT NULL DEFAULT NOW(),
    ultimo_acceso    TIMESTAMP
);

DROP TRIGGER IF EXISTS trg_usuarios_sin_borrado ON usuarios;
CREATE TRIGGER trg_usuarios_sin_borrado
    BEFORE DELETE ON usuarios
    FOR EACH ROW EXECUTE FUNCTION fn_bloquear_modificacion_historica();

DROP TRIGGER IF EXISTS trg_usuarios_sin_truncate ON usuarios;
CREATE TRIGGER trg_usuarios_sin_truncate
    BEFORE TRUNCATE ON usuarios
    FOR EACH STATEMENT EXECUTE FUNCTION fn_bloquear_modificacion_historica();

-- Whose data everything stored before there were users is: samuel or, without him, the first admin.
-- NULL while there are no users.
CREATE OR REPLACE FUNCTION fn_propietario_inicial()
RETURNS INT
LANGUAGE sql STABLE
SET search_path = career_radar
AS $$
    SELECT coalesce(
        (SELECT id FROM usuarios WHERE nombre_usuario = 'samuel'),
        (SELECT id FROM usuarios WHERE es_admin ORDER BY id LIMIT 1));
$$;

-- -----------------------------------------------------------------------------
-- categorias_usuario (Phase 6.5, 2026-12-29): which categories each user has turned on.
-- categorias_config keeps the common data (names, CVs) and the initial state for new users.
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS categorias_usuario (
    usuario_id      INT          NOT NULL REFERENCES usuarios (id) ON DELETE RESTRICT,
    codigo          VARCHAR(20)  NOT NULL REFERENCES categorias_config (codigo) ON DELETE RESTRICT,
    activa          BOOLEAN      NOT NULL,
    actualizado_en  TIMESTAMP    NOT NULL DEFAULT NOW(),
    PRIMARY KEY (usuario_id, codigo)
);

-- Users that already exist. ON CONFLICT: keeps what each one has chosen.
INSERT INTO categorias_usuario (usuario_id, codigo, activa, actualizado_en)
    SELECT u.id, c.codigo, c.activa, c.actualizado_en FROM usuarios u CROSS JOIN categorias_config c
ON CONFLICT DO NOTHING;

-- -----------------------------------------------------------------------------
-- Fase 5: fuentes de la búsqueda automática (solo APIs públicas u oficiales).
-- Una fila = una búsqueda (palabras clave + ubicación en Adzuna/Jooble) o el
-- tablero público de una empresa (Greenhouse/Lever). Para dejar de usar una
-- fuente se desactiva (active = FALSE); last_* guarda el resultado de la última pasada.
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS job_sources (
    id            SERIAL       PRIMARY KEY,
    kind          VARCHAR(20)  NOT NULL
        CONSTRAINT job_sources_kind_check CHECK (kind IN ('ADZUNA', 'JOOBLE', 'GREENHOUSE', 'LEVER', 'GETONBRD', 'INFOJOBS', 'ASHBY', 'FEINA_ACTIVA')),
    target        VARCHAR(200) NOT NULL CHECK (btrim(target) <> ''),
    location      VARCHAR(100),
    active        BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMP    NOT NULL DEFAULT NOW(),
    last_run_at   TIMESTAMP,
    last_status   VARCHAR(20)  CHECK (last_status IN ('OK', 'ERROR', 'BLOCKED', 'NO_KEY')),
    last_message  TEXT,
    last_found    INT,
    last_created  INT
);

-- Get on Board, InfoJobs (2026-12-15), Ashby and Feina Activa (2026-12-16): widen the kind CHECK on databases created before it (idempotent).
ALTER TABLE job_sources DROP CONSTRAINT IF EXISTS job_sources_kind_check;
ALTER TABLE job_sources ADD CONSTRAINT job_sources_kind_check
    CHECK (kind IN ('ADZUNA', 'JOOBLE', 'GREENHOUSE', 'LEVER', 'GETONBRD', 'INFOJOBS', 'ASHBY', 'FEINA_ACTIVA'));

-- -----------------------------------------------------------------------------
-- Each row belongs to one user (Phase 6.5, 2026-12-29).
-- What already exists goes to fn_propietario_inicial() WITHOUT any UPDATE: ADD COLUMN with a constant
-- DEFAULT only touches the catalog, so no row is rewritten and the immutability triggers never fire.
-- The DEFAULT is then dropped: every new row has to say whose it is.
-- historial_estados has no usuario_id: the owner is the one of its offer.
-- -----------------------------------------------------------------------------
DO $$
DECLARE
    tablas       CONSTANT TEXT[] := ARRAY['cuentas_portales', 'ofertas', 'importaciones_hoja', 'job_sources'];
    propietario  CONSTANT INT := fn_propietario_inicial();
    pendientes   TEXT[];
    tabla        TEXT;
    con_filas    BOOLEAN;
BEGIN
    SELECT coalesce(array_agg(t), '{}') INTO pendientes FROM unnest(tablas) AS t
        WHERE NOT EXISTS (SELECT 1 FROM pg_attribute
                          WHERE attrelid = t::regclass AND attname = 'usuario_id' AND NOT attisdropped);

    -- An older database with data but no users yet: nobody to give the rows to. All or nothing.
    IF propietario IS NULL THEN
        FOREACH tabla IN ARRAY pendientes LOOP
            EXECUTE format('SELECT EXISTS (SELECT 1 FROM %I)', tabla) INTO con_filas;
            IF con_filas THEN
                RAISE WARNING 'career-radar: usuario_id not added, there are rows but no admin yet. '
                    'Create one with --crear-admin=<name> and apply schema.sql again.';
                RETURN;
            END IF;
        END LOOP;
    END IF;

    FOREACH tabla IN ARRAY pendientes LOOP
        EXECUTE format('ALTER TABLE %I ADD COLUMN usuario_id INT NOT NULL %s REFERENCES usuarios (id) ON DELETE RESTRICT',
            tabla, CASE WHEN propietario IS NULL THEN '' ELSE 'DEFAULT ' || propietario END);
    END LOOP;
    -- Every time, not only after adding the column: going back to an older version sets a DEFAULT (see the manual).
    FOREACH tabla IN ARRAY tablas LOOP
        EXECUTE format('ALTER TABLE %I ALTER COLUMN usuario_id DROP DEFAULT', tabla);
    END LOOP;

    -- Uniqueness per user: two people can have the same offer, portal or search, each with their own row.
    -- The new constraint is always created before the old one goes.
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'ofertas'::regclass AND conname = 'uq_ofertas_usuario_url') THEN
        ALTER TABLE ofertas ADD CONSTRAINT uq_ofertas_usuario_url UNIQUE (usuario_id, url_oferta);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'ofertas'::regclass AND conname = 'uq_ofertas_usuario_hash') THEN
        ALTER TABLE ofertas ADD CONSTRAINT uq_ofertas_usuario_hash UNIQUE (usuario_id, hash_dedup);
    END IF;
    ALTER TABLE ofertas DROP CONSTRAINT IF EXISTS ofertas_url_oferta_key;
    ALTER TABLE ofertas DROP CONSTRAINT IF EXISTS uq_ofertas_hash_dedup;
    CREATE INDEX IF NOT EXISTS idx_ofertas_usuario_estado_score
        ON ofertas (usuario_id, estado, score_compatibilidad DESC);

    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'cuentas_portales'::regclass AND conname = 'uq_cuentas_usuario_portal') THEN
        ALTER TABLE cuentas_portales ADD CONSTRAINT uq_cuentas_usuario_portal UNIQUE (usuario_id, portal);
    END IF;
    ALTER TABLE cuentas_portales DROP CONSTRAINT IF EXISTS cuentas_portales_portal_key;

    CREATE UNIQUE INDEX IF NOT EXISTS uq_job_sources_usuario
        ON job_sources (usuario_id, kind, lower(btrim(target)), coalesce(lower(btrim(location)), ''));
    DROP INDEX IF EXISTS uq_job_sources;
END;
$$;

-- Samuel's searches. They belong to the initial owner; any other user starts with none.
CREATE OR REPLACE FUNCTION fn_sembrar_fuentes(p_usuario INT)
RETURNS void
LANGUAGE plpgsql
SET search_path = career_radar
AS $$
BEGIN
    -- Nobody to give them to, or an older database still waiting for its first admin (see the WARNING above).
    IF p_usuario IS NULL OR NOT EXISTS (SELECT 1 FROM pg_attribute
            WHERE attrelid = 'job_sources'::regclass AND attname = 'usuario_id' AND NOT attisdropped) THEN
        RETURN;
    END IF;
    INSERT INTO job_sources (usuario_id, kind, target, location)
    SELECT p_usuario, v.kind, v.target, v.location FROM (VALUES
        ('ADZUNA', 'java junior', 'Barcelona'),
        ('ADZUNA', 'desarrollador java', 'Barcelona'),
        ('ADZUNA', 'tecnico sistemas junior', 'Barcelona'),
        ('ADZUNA', 'soporte informatico', 'Barcelona'),
        ('ADZUNA', 'qa tester', 'Barcelona'),
        ('ADZUNA', 'moderador contenido', 'Barcelona'),
        ('ADZUNA', 'java junior teletrabajo', NULL),
        ('JOOBLE', 'java junior', 'Barcelona'),
        ('JOOBLE', 'tecnico sistemas junior', 'Barcelona'),
        ('JOOBLE', 'qa tester junior', 'Barcelona'),
        ('JOOBLE', 'moderador de contenido', 'Barcelona'),
        ('JOOBLE', 'java junior remoto', 'España'),
        ('GREENHOUSE', 'wallapop', NULL),
        ('GREENHOUSE', 'typeform', NULL),
        ('GREENHOUSE', 'newrelic', NULL),
        ('GREENHOUSE', 'bitpanda', NULL),
        ('LEVER', 'lodgify', NULL),
        ('GETONBRD', 'java', NULL),
        ('GETONBRD', 'qa', NULL),
        ('GETONBRD', 'soporte', NULL),
        ('INFOJOBS', 'java junior', 'barcelona'),
        ('INFOJOBS', 'programador java', 'barcelona'),
        ('INFOJOBS', 'tecnico soporte informatico', 'barcelona'),
        ('INFOJOBS', 'java junior teletrabajo', NULL),
        -- Searches in Catalan (2026-12-16). Not on Adzuna, to keep its small free quota.
        ('JOOBLE', 'desenvolupador', 'Barcelona'),
        ('JOOBLE', 'tecnic informatic', 'Barcelona'),
        ('INFOJOBS', 'desenvolupador', 'barcelona'),
        ('INFOJOBS', 'tecnic informatic', 'barcelona'),
        -- Call center / customer service (2026-12-16, category turned on before its CV exists).
        ('JOOBLE', 'atencion al cliente', 'Barcelona'),
        ('INFOJOBS', 'atencion al cliente', 'barcelona'),
        ('ASHBY', 'capchase', NULL),
        ('FEINA_ACTIVA', 'informat', 'Barcelona'),
        ('FEINA_ACTIVA', 'programador', 'Barcelona'),
        ('FEINA_ACTIVA', 'desenvolupador', 'Barcelona'),
        ('FEINA_ACTIVA', 'desarrollador', 'Barcelona'),
        ('FEINA_ACTIVA', 'helpdesk', 'Barcelona'),
        ('FEINA_ACTIVA', 'soporte', 'Barcelona'),
        ('FEINA_ACTIVA', 'sistemes', 'Barcelona'),
        ('FEINA_ACTIVA', 'web', 'Barcelona'),
        ('FEINA_ACTIVA', 'qa', 'Barcelona'),
        ('FEINA_ACTIVA', 'teleoperador', 'Barcelona'),
        ('FEINA_ACTIVA', 'atencion cliente', 'Barcelona'),
        ('FEINA_ACTIVA', 'atencio client', 'Barcelona'),
        -- Administrative back office (2026-12-19). Not on Adzuna, to keep its small free quota.
        ('JOOBLE', 'administrativo back office', 'Barcelona'),
        ('INFOJOBS', 'back office', 'barcelona'),
        ('INFOJOBS', 'auxiliar administrativo', 'barcelona'),
        ('FEINA_ACTIVA', 'administratiu', 'Barcelona'),
        ('FEINA_ACTIVA', 'administrativo', 'Barcelona'),
        ('FEINA_ACTIVA', 'back office', 'Barcelona'),
        -- OSINT / fraud on its own (2026-12-19).
        ('JOOBLE', 'analista osint', 'España'),
        ('JOOBLE', 'analista de fraude', 'Barcelona'),
        ('INFOJOBS', 'analista de fraude', 'barcelona'),
        -- Titles from the back office CV and jobs that fit it (2026-12-19).
        ('JOOBLE', 'gestion de datos', 'Barcelona'),
        ('JOOBLE', 'data entry', 'Barcelona'),
        ('JOOBLE', 'calidad de datos', 'Barcelona'),
        ('JOOBLE', 'back office ingles', 'Barcelona'),
        ('JOOBLE', 'administrativo ingles', 'Barcelona'),
        ('JOOBLE', 'tramitador', 'Barcelona'),
        ('JOOBLE', 'content moderator', 'España'),
        ('JOOBLE', 'data annotator', 'España'),
        ('FEINA_ACTIVA', 'moderador', 'Barcelona'),
        ('FEINA_ACTIVA', 'tramitador', 'Barcelona'),
        ('FEINA_ACTIVA', 'data entry', 'Barcelona')
    ) AS v (kind, target, location)
    ON CONFLICT DO NOTHING;
END;
$$;

SELECT fn_sembrar_fuentes(fn_propietario_inicial());

-- What a new user starts with: their own category switches and, only for the very first user, the searches above.
-- -----------------------------------------------------------------------------
-- CIUDAD_* (Phase 7.2, 2026-12-29): on-site or hybrid in the user's own city when it is not Barcelona.
-- Widens the CHECK on databases created before it (idempotent; no row is changed).
-- -----------------------------------------------------------------------------
ALTER TABLE ofertas DROP CONSTRAINT IF EXISTS chk_ofertas_modalidad;
ALTER TABLE ofertas ADD CONSTRAINT chk_ofertas_modalidad
    CHECK (modalidad IN ('BARCELONA_PRESENCIAL', 'BARCELONA_HIBRIDO', 'CIUDAD_PRESENCIAL', 'CIUDAD_HIBRIDO',
                         'REMOTO_ESPANA', 'REMOTO_INTERNACIONAL', 'OTRA'));

-- -----------------------------------------------------------------------------
-- Candidate profile (Phases 7.1 and 7.2, 2026-12-29): what each user can do and what they look for.
-- The score uses the profile of the owner of the offer. Offers already saved are never scored again.
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS perfiles_candidato (
    usuario_id          INT           PRIMARY KEY REFERENCES usuarios (id) ON DELETE RESTRICT,
    -- Gross yearly salary used as a guide, never to discard. NULL = the user has not said.
    salario_referencia  NUMERIC(10,2) CONSTRAINT chk_perfiles_salario CHECK (salario_referencia > 0),
    -- City where they can work on site or hybrid. NULL = not said (the location scores neutral).
    ciudad              VARCHAR(100)  CONSTRAINT chk_perfiles_ciudad CHECK (ciudad = btrim(ciudad) AND ciudad <> ''),
    -- Up to how many years of required experience suit them. NULL = not said (the level scores neutral).
    anos_experiencia    SMALLINT      CONSTRAINT chk_perfiles_experiencia CHECK (anos_experiencia BETWEEN 0 AND 60),
    -- Languages their CVs cover. NULL = not said. Catalan offers use the Spanish CV, so ES covers them too.
    idiomas             TEXT[]        CONSTRAINT chk_perfiles_idiomas
        CHECK (cardinality(idiomas) > 0 AND idiomas <@ ARRAY['ES', 'EN', 'CA']),
    actualizado_en      TIMESTAMP     NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS habilidades_usuario (
    usuario_id      INT          NOT NULL REFERENCES perfiles_candidato (usuario_id) ON DELETE RESTRICT,
    nombre          VARCHAR(60)  NOT NULL CONSTRAINT chk_habilidades_nombre CHECK (nombre = btrim(nombre) AND nombre <> ''),
    -- NULL = counts in every category; otherwise only in these.
    solo_categorias TEXT[]       CONSTRAINT chk_habilidades_categorias CHECK (cardinality(solo_categorias) > 0),
    PRIMARY KEY (usuario_id, nombre)
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_habilidades_usuario_nombre ON habilidades_usuario (usuario_id, lower(nombre));

-- Empty profile, or for the initial user the one that was fixed in the code until now, except the reference
-- salary: that is personal and lives only in the database.
-- Only when the user has no profile yet: applying this file again never brings back a skill they removed.
CREATE OR REPLACE FUNCTION fn_inicializar_perfil(p_usuario INT, p_inicial BOOLEAN)
RETURNS void
LANGUAGE plpgsql
SET search_path = career_radar
AS $$
BEGIN
    INSERT INTO perfiles_candidato (usuario_id, ciudad, anos_experiencia, idiomas)
        VALUES (p_usuario, CASE WHEN p_inicial THEN 'Barcelona' END,
                CASE WHEN p_inicial THEN 2 END, CASE WHEN p_inicial THEN ARRAY['ES', 'EN'] END)
    ON CONFLICT DO NOTHING;
    IF FOUND AND p_inicial THEN
        INSERT INTO habilidades_usuario (usuario_id, nombre, solo_categorias) VALUES
            (p_usuario, 'Java',          NULL),
            (p_usuario, 'SQL',           NULL),
            (p_usuario, 'PostgreSQL',    NULL),
            (p_usuario, 'Linux',         NULL),
            (p_usuario, 'Docker',        NULL),
            (p_usuario, 'Git',           NULL),
            (p_usuario, 'Maven',         NULL),
            (p_usuario, 'Python',        NULL),
            (p_usuario, 'OSINT',         ARRAY['MOD_OPS']),
            (p_usuario, 'Excel',         ARRAY['MOD_OPS', 'BACK_OFFICE']),
            (p_usuario, 'Google Sheets', ARRAY['MOD_OPS', 'BACK_OFFICE']),
            (p_usuario, 'Jira',          ARRAY['BACK_OFFICE']);
    END IF;
END;
$$;

DO $$
BEGIN
    PERFORM fn_inicializar_perfil(id, id IS NOT DISTINCT FROM fn_propietario_inicial()) FROM usuarios;
END;
$$;

CREATE OR REPLACE FUNCTION fn_inicializar_usuario()
RETURNS trigger
LANGUAGE plpgsql
SET search_path = career_radar
AS $$
BEGIN
    INSERT INTO categorias_usuario (usuario_id, codigo, activa)
        SELECT NEW.id, codigo, activa FROM categorias_config
    ON CONFLICT DO NOTHING;
    IF NOT EXISTS (SELECT 1 FROM usuarios WHERE id <> NEW.id) THEN
        PERFORM fn_sembrar_fuentes(NEW.id);
        PERFORM fn_inicializar_perfil(NEW.id, TRUE);
    ELSE
        PERFORM fn_inicializar_perfil(NEW.id, FALSE);
    END IF;
    RETURN NULL;
END;
$$;

DROP TRIGGER IF EXISTS trg_usuarios_inicializar ON usuarios;
CREATE TRIGGER trg_usuarios_inicializar
    AFTER INSERT ON usuarios
    FOR EACH ROW EXECUTE FUNCTION fn_inicializar_usuario();

COMMIT;
