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
    perfil_asignado        VARCHAR(10)   NOT NULL
        CONSTRAINT chk_ofertas_perfil CHECK (perfil_asignado IN ('DEV', 'IT', 'MOD_OPS')),
    idioma                 VARCHAR(5)    NOT NULL
        CONSTRAINT chk_ofertas_idioma CHECK (idioma IN ('ES', 'EN')),
    cv_archivo             VARCHAR(50)   NOT NULL,
    modalidad              VARCHAR(25)   NOT NULL
        CONSTRAINT chk_ofertas_modalidad
        CHECK (modalidad IN ('BARCELONA_PRESENCIAL', 'BARCELONA_HIBRIDO', 'REMOTO_ESPANA', 'OTRA')),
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
                          'ENTREVISTA', 'OFERTA', 'CONTRATADO', 'DESCARTADA')),
    motivo_descarte        TEXT,
    fecha_publicacion      DATE,
    fecha_deteccion        TIMESTAMP     NOT NULL DEFAULT NOW(),
    fecha_aplicacion       TIMESTAMP,
    notas_usuario          TEXT,

    -- Deduplicación por hash normalizado de empresa + título + portal
    -- (minúsculas, sin espacios sobrantes). Lo calcula PostgreSQL, no la app.
    hash_dedup             CHAR(32)      GENERATED ALWAYS AS (
        md5(
            lower(regexp_replace(btrim(empresa),       '\s+', ' ', 'g')) || '|' ||
            lower(regexp_replace(btrim(titulo_puesto), '\s+', ' ', 'g')) || '|' ||
            lower(regexp_replace(btrim(portal_origen), '\s+', ' ', 'g'))
        )
    ) STORED,

    -- Regla 2: solo uno de los 6 PDFs estáticos, y el que corresponde a perfil + idioma.
    CONSTRAINT chk_ofertas_cv_coherente CHECK (
        (perfil_asignado, idioma, cv_archivo) IN (
            ('DEV',     'ES', 'CV_Dev_ES.pdf'),
            ('DEV',     'EN', 'CV_Dev_EN.pdf'),
            ('IT',      'ES', 'CV_IT_ES.pdf'),
            ('IT',      'EN', 'CV_IT_EN.pdf'),
            ('MOD_OPS', 'ES', 'CV_ModOps_ES.pdf'),
            ('MOD_OPS', 'EN', 'CV_ModOps_EN.pdf')
        )
    ),
    -- Regla 7: sin salario explícito en la oferta no se guardan cifras.
    CONSTRAINT chk_ofertas_salario_sin_inventar CHECK (
        salario_explicito OR (salario_min IS NULL AND salario_max IS NULL)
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
                                'ENTREVISTA', 'OFERTA', 'CONTRATADO', 'DESCARTADA')),
    cambiado_en      TIMESTAMP    NOT NULL DEFAULT NOW(),
    comentario       TEXT
);

CREATE INDEX IF NOT EXISTS idx_historial_oferta ON historial_estados (oferta_id, cambiado_en);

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

COMMIT;
