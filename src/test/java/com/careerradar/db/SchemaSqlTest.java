package com.careerradar.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.careerradar.dedup.ClaveDeduplicacion;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;

/**
 * Aplica db/schema.sql en un PostgreSQL 16 TEMPORAL (proceso local que se borra
 * al terminar). No usa homelab-postgres ni ningún contenedor.
 */
class SchemaSqlTest {

    private static EmbeddedPostgres pg;
    private static String schemaSql;
    private Connection con;

    @BeforeAll
    static void arrancar() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        schemaSql = Files.readString(Path.of("db/schema.sql"));
    }

    @AfterAll
    static void parar() throws Exception {
        if (pg != null) {
            pg.close();
        }
    }

    @BeforeEach
    void esquemaLimpio() throws Exception {
        con = pg.getPostgresDatabase().getConnection();
        try (Statement st = con.createStatement()) {
            st.execute("DROP SCHEMA IF EXISTS career_radar CASCADE");
            st.execute(schemaSql);
            st.execute("SET search_path TO career_radar");
        }
    }

    private void sql(String s) throws SQLException {
        try (Statement st = con.createStatement()) {
            st.execute(s);
        }
    }

    private long contar(String tabla) throws SQLException {
        try (Statement st = con.createStatement(); ResultSet rs = st.executeQuery("SELECT count(*) FROM " + tabla)) {
            rs.next();
            return rs.getLong(1);
        }
    }

    /** INSERT mínimo válido de una oferta (DEV/ES, score 75). */
    private static String oferta(String url, String empresa, String titulo) {
        return ofertaCon(url, empresa, titulo, "", "");
    }

    /** Igual, añadiendo columnas extra (ej. columnas "salario_min", valores "22000"). */
    private static String ofertaCon(String url, String empresa, String titulo, String columnas, String valores) {
        String cols = columnas.isEmpty() ? "" : ", " + columnas;
        String vals = valores.isEmpty() ? "" : ", " + valores;
        return """
            INSERT INTO ofertas (url_oferta, portal_origen, canal_envio, empresa, titulo_puesto,
                perfil_asignado, idioma, cv_archivo, modalidad, score_compatibilidad,
                desglose_score, probabilidad_llamada%s)
            VALUES ('%s', 'InfoJobs', 'PORTAL_INTERNO', '%s', '%s',
                'DEV', 'ES', 'CV_Dev_ES.pdf', 'BARCELONA_HIBRIDO', 75,
                '{"rol":25}', 'MEDIA'%s)
            """.formatted(cols, url, empresa, titulo, vals);
    }

    @Test
    void esIdempotenteYNoBorraDatos() throws Exception {
        sql(oferta("https://a/1", "Acme", "Backend Junior"));
        sql(schemaSql);
        sql("SET search_path TO career_radar");
        assertThat(contar("ofertas")).isEqualTo(1);
    }

    @Test
    void reapplyingTheSchemaAddsCaducadaToAnOlderDatabase() throws Exception {
        // A database created before CADUCADA existed: the old CHECKs without it.
        sql("ALTER TABLE ofertas DROP CONSTRAINT chk_ofertas_estado");
        sql("""
                ALTER TABLE ofertas ADD CONSTRAINT chk_ofertas_estado CHECK (estado IN ('DETECTADA', 'LISTA_PARA_REVISAR',
                    'APLICADA', 'PRUEBA_TECNICA', 'ENTREVISTA', 'OFERTA', 'CONTRATADO', 'DESCARTADA'))
                """);
        sql(oferta("https://a/1", "Acme", "Backend Junior"));
        assertThatThrownBy(() -> sql("UPDATE ofertas SET estado = 'CADUCADA'")).isInstanceOf(SQLException.class);

        sql(schemaSql);
        sql("SET search_path TO career_radar");
        sql("UPDATE ofertas SET estado = 'CADUCADA'");
        sql("INSERT INTO historial_estados (oferta_id, estado_anterior, estado_nuevo) SELECT id, 'DETECTADA', 'CADUCADA' FROM ofertas");
        assertThat(contar("ofertas")).isEqualTo(1);
        assertThatThrownBy(() -> sql("UPDATE ofertas SET estado = 'INVENTADO'")).isInstanceOf(SQLException.class);
    }

    @Test
    void reapplyingTheSchemaAllowsCatalanOffersOnAnOlderDatabase() throws Exception {
        // A database created before CA existed.
        sql("ALTER TABLE ofertas DROP CONSTRAINT chk_ofertas_idioma");
        sql("ALTER TABLE ofertas ADD CONSTRAINT chk_ofertas_idioma CHECK (idioma IN ('ES', 'EN'))");
        String catalan = oferta("https://a/ca", "Acme", "Tècnic/a").replace("'DEV', 'ES', 'CV_Dev_ES.pdf'", "'DEV', 'CA', 'CV_Dev_ES.pdf'");
        assertThatThrownBy(() -> sql(catalan)).isInstanceOf(SQLException.class);

        sql(schemaSql);
        sql("SET search_path TO career_radar");
        sql(catalan);
        assertThat(contar("ofertas")).isEqualTo(1);
        // A Catalan offer must still use the Spanish CV of its category.
        String wrongCv = oferta("https://a/ca2", "Beta", "Tècnic/a 2").replace("'DEV', 'ES', 'CV_Dev_ES.pdf'", "'DEV', 'CA', 'CV_Dev_EN.pdf'");
        assertThatThrownBy(() -> sql(wrongCv)).isInstanceOf(SQLException.class);
    }

    @Test
    void insertaOfertaValidaConValoresPorDefecto() throws Exception {
        sql(oferta("https://a/1", "Acme", "Backend Junior"));
        try (Statement st = con.createStatement();
             ResultSet rs = st.executeQuery("SELECT estado, nivel, tipo_contrato, salario_min, hash_dedup FROM ofertas")) {
            rs.next();
            assertThat(rs.getString("estado")).isEqualTo("DETECTADA");
            assertThat(rs.getString("nivel")).isEqualTo("NO_ESPECIFICADO");
            assertThat(rs.getString("tipo_contrato")).isEqualTo("NO_ESPECIFICADO");
            assertThat(rs.getObject("salario_min")).isNull();
            assertThat(rs.getString("hash_dedup")).hasSize(32);
        }
    }

    @Test
    void deduplicaPorUrl() throws Exception {
        sql(oferta("https://a/1", "Acme", "Backend Junior"));
        assertThatThrownBy(() -> sql(oferta("https://a/1", "Otra", "Otro")))
                .hasMessageContaining("url_oferta");
    }

    @Test
    void deduplicaPorHashNormalizado() throws Exception {
        sql(oferta("https://a/1", "Acme", "Backend Junior"));
        assertThatThrownBy(() -> sql(oferta("https://b/2", "  ACME ", "backend   junior")))
                .hasMessageContaining("uq_ofertas_hash_dedup");
    }

    @Test
    void soloAdmiteElCvQueCorrespondeAPerfilEIdioma() {
        assertThatThrownBy(() -> sql(oferta("https://a/1", "Acme", "X")
                .replace("'CV_Dev_ES.pdf'", "'CV_IT_ES.pdf'")))
                .hasMessageContaining("chk_ofertas_cv_coherente");
        assertThatThrownBy(() -> sql(oferta("https://a/2", "Acme", "Y")
                .replace("'CV_Dev_ES.pdf'", "'CV_Inventado.pdf'")))
                .hasMessageContaining("chk_ofertas_cv_coherente");
    }

    @Test
    void noGuardaSalarioSiNoEsExplicito() throws Exception {
        assertThatThrownBy(() -> sql(ofertaCon("https://a/1", "Acme", "X", "salario_min", "22000")))
                .hasMessageContaining("chk_ofertas_salario_sin_inventar");
        // Con salario hay que decir si venía anual o mensual.
        assertThatThrownBy(() -> sql(ofertaCon("https://a/2", "Acme", "Y", "salario_explicito, salario_min", "TRUE, 22000")))
                .hasMessageContaining("chk_ofertas_salario_periodo_coherente");
        sql(ofertaCon("https://a/3", "Acme", "Z", "salario_explicito, salario_min, salario_periodo_origen",
                "TRUE, 18000, 'MENSUAL'"));
        assertThat(contar("ofertas")).isEqualTo(1);
    }

    @Test
    void scoreFueraDeRangoYUmbralDeRevision() {
        assertThatThrownBy(() -> sql(oferta("https://a/1", "Acme", "X").replace(" 75,", " 101,")))
                .hasMessageContaining("chk_ofertas_score");
        assertThatThrownBy(() -> sql(ofertaCon("https://a/2", "Acme", "Y", "estado", "'LISTA_PARA_REVISAR'")))
                .hasMessageContaining("chk_ofertas_lista_requiere_90");
    }

    @Test
    void noSePuedenBorrarOfertas() throws Exception {
        sql(oferta("https://a/1", "Acme", "X"));
        assertThatThrownBy(() -> sql("DELETE FROM ofertas")).hasMessageContaining("no está permitido");
        assertThatThrownBy(() -> sql("TRUNCATE ofertas CASCADE")).hasMessageContaining("no está permitido");
        assertThat(contar("ofertas")).isEqualTo(1);
    }

    @Test
    void historialEsSoloInsercion() throws Exception {
        sql(oferta("https://a/1", "Acme", "X"));
        sql("INSERT INTO historial_estados (oferta_id, estado_anterior, estado_nuevo) "
                + "SELECT id, 'DETECTADA', 'APLICADA' FROM ofertas");
        assertThatThrownBy(() -> sql("UPDATE historial_estados SET comentario = 'x'"))
                .hasMessageContaining("no está permitido");
        assertThatThrownBy(() -> sql("DELETE FROM historial_estados")).hasMessageContaining("no está permitido");
        assertThat(contar("historial_estados")).isEqualTo(1);
    }

    @Test
    void cuentasPortalesNoTieneColumnaDeContrasena() throws Exception {
        try (Statement st = con.createStatement(); ResultSet rs = st.executeQuery("""
                SELECT count(*) FROM information_schema.columns
                WHERE table_schema = 'career_radar' AND table_name = 'cuentas_portales'
                  AND (column_name ILIKE '%pass%' OR column_name ILIKE '%contrase%'
                       OR column_name ILIKE '%secret%' OR column_name ILIKE '%token%')
                """)) {
            rs.next();
            assertThat(rs.getLong(1)).isZero();
        }
        assertThatThrownBy(() -> sql("""
                INSERT INTO cuentas_portales (portal, usuario_email, metodo_acceso, url_login, referencia_gestor_claves)
                VALUES ('InfoJobs', 'yo@example.com', 'CONTRASENA', 'https://x', 'Bitwarden - InfoJobs')
                """)).hasMessageContaining("chk_cuentas_metodo_acceso");
    }

    @Test
    void elHashDeJavaCoincideConElDePostgres() throws Exception {
        String empresa = "  Ácme\tSoluciones  S.L. ";
        String titulo = "Desarrollador/a   BACKEND Junior";
        String portal = " InfoJobs";
        try (var ps = con.prepareStatement("""
                INSERT INTO ofertas (url_oferta, portal_origen, canal_envio, empresa, titulo_puesto,
                    perfil_asignado, idioma, cv_archivo, modalidad, score_compatibilidad,
                    desglose_score, probabilidad_llamada)
                VALUES ('https://a/1', ?, 'PORTAL_INTERNO', ?, ?, 'DEV', 'ES', 'CV_Dev_ES.pdf',
                    'BARCELONA_HIBRIDO', 75, '{}', 'MEDIA')
                RETURNING hash_dedup
                """)) {
            ps.setString(1, portal);
            ps.setString(2, empresa);
            ps.setString(3, titulo);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                assertThat(rs.getString(1)).isEqualTo(ClaveDeduplicacion.hash(empresa, titulo, portal));
            }
        }
    }

    @Test
    void ventaEnFrioPorDefectoFalseYRemotoInternacionalValido() throws Exception {
        sql(ofertaCon("https://a/1", "Acme", "X", "modalidad", "'REMOTO_INTERNACIONAL'")
                .replace(", 'BARCELONA_HIBRIDO', 75,", ", 75,")
                .replace("cv_archivo, modalidad, score", "cv_archivo, score"));
        sql(ofertaCon("https://a/2", "Acme", "Y", "es_venta_en_frio", "TRUE"));
        try (Statement st = con.createStatement(); ResultSet rs = st.executeQuery(
                "SELECT url_oferta, es_venta_en_frio, modalidad FROM ofertas ORDER BY url_oferta")) {
            rs.next();
            assertThat(rs.getBoolean("es_venta_en_frio")).isFalse();
            assertThat(rs.getString("modalidad")).isEqualTo("REMOTO_INTERNACIONAL");
            rs.next();
            assertThat(rs.getBoolean("es_venta_en_frio")).isTrue();
        }
    }

    @Test
    void callCenterUsaSuPropioCv() throws Exception {
        sql(oferta("https://a/1", "Acme", "Teleoperador")
                .replace("'DEV', 'ES', 'CV_Dev_ES.pdf'", "'CALL_CENTER', 'ES', 'CV_CallCenter_ES.pdf'"));
        assertThatThrownBy(() -> sql(oferta("https://a/2", "Acme", "Otro")
                .replace("'DEV', 'ES', 'CV_Dev_ES.pdf'", "'CALL_CENTER', 'ES', 'CV_IT_ES.pdf'")))
                .hasMessageContaining("chk_ofertas_cv_coherente");
    }

    @Test
    void dominiosBloqueadosIniciales() throws Exception {
        try (Statement st = con.createStatement(); ResultSet rs = st.executeQuery(
                "SELECT dominio FROM dominios_bloqueados WHERE activo ORDER BY dominio")) {
            rs.next();
            assertThat(rs.getString(1)).isEqualTo("jobleads.com");
            rs.next();
            assertThat(rs.getString(1)).isEqualTo("trabajo.org");
            assertThat(rs.next()).isFalse();
        }
    }

    @Test
    void dominiosBloqueadosSeEditanSinPerderLoEditadoAlReaplicar() throws Exception {
        sql("INSERT INTO dominios_bloqueados (dominio, motivo) VALUES ('ejemplo-malo.com', 'spam')");
        sql("UPDATE dominios_bloqueados SET activo = false WHERE dominio = 'jobleads.com'");
        sql(schemaSql);
        sql("SET search_path TO career_radar");
        assertThat(contar("dominios_bloqueados")).isEqualTo(3);
        try (Statement st = con.createStatement(); ResultSet rs = st.executeQuery(
                "SELECT activo FROM dominios_bloqueados WHERE dominio = 'jobleads.com'")) {
            rs.next();
            assertThat(rs.getBoolean(1)).isFalse();
        }
    }

    @Test
    void dominioConFormatoIncorrectoSeRechaza() {
        for (String malo : new String[] {"https://jobleads.com", "www.jobleads.com", "JobLeads.com", "jobleads.com/es", "jobleads"}) {
            assertThatThrownBy(() -> sql("INSERT INTO dominios_bloqueados (dominio) VALUES ('" + malo + "')"))
                    .as(malo)
                    .hasMessageContaining("chk_dominios_formato");
        }
    }

    @Test
    void categoriasInicialesConCallCenterDesactivada() throws Exception {
        try (Statement st = con.createStatement(); ResultSet rs = st.executeQuery(
                "SELECT codigo FROM categorias_config WHERE activa ORDER BY codigo")) {
            StringBuilder activas = new StringBuilder();
            while (rs.next()) {
                activas.append(rs.getString(1)).append(' ');
            }
            assertThat(activas.toString().strip()).isEqualTo("BACK_OFFICE DEV EXPLORAR IT MOD_OPS");
        }
        assertThatThrownBy(() -> sql("UPDATE categorias_config SET cv_es_default = 'CV_Dev_ES.pdf' WHERE codigo = 'IT'"))
                .hasMessageContaining("chk_categorias_cv");
    }
}
