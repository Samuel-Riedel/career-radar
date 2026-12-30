package com.careerradar.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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

    /** Creates the user "duena" when missing: every offer belongs to somebody. */
    private static final String DUENA = "INSERT INTO usuarios (nombre_usuario, nombre_visible, hash_contrasena, es_admin) "
            + "VALUES ('duena', 'Dueña', '$2a$12$" + "x".repeat(53) + "', TRUE) ON CONFLICT DO NOTHING;\n";
    private static final String ID_DUENA = "(SELECT id FROM usuarios WHERE nombre_usuario = 'duena')";

    /** INSERT mínimo válido de una oferta (DEV/ES, score 75). */
    private static String oferta(String url, String empresa, String titulo) {
        return ofertaCon(url, empresa, titulo, "", "");
    }

    /** Igual, añadiendo columnas extra (ej. columnas "salario_min", valores "22000"). */
    private static String ofertaCon(String url, String empresa, String titulo, String columnas, String valores) {
        String cols = columnas.isEmpty() ? "" : ", " + columnas;
        String vals = valores.isEmpty() ? "" : ", " + valores;
        return DUENA + """
            INSERT INTO ofertas (usuario_id, url_oferta, portal_origen, canal_envio, empresa, titulo_puesto,
                perfil_asignado, idioma, cv_archivo, modalidad, score_compatibilidad,
                desglose_score, probabilidad_llamada%s)
            VALUES (%s, '%s', 'InfoJobs', 'PORTAL_INTERNO', '%s', '%s',
                'DEV', 'ES', 'CV_Dev_ES.pdf', 'BARCELONA_HIBRIDO', 75,
                '{"rol":25}', 'MEDIA'%s)
            """.formatted(cols, ID_DUENA, url, empresa, titulo, vals);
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
                .hasMessageContaining("uq_ofertas_usuario_url");
    }

    @Test
    void deduplicaPorHashNormalizado() throws Exception {
        sql(oferta("https://a/1", "Acme", "Backend Junior"));
        assertThatThrownBy(() -> sql(oferta("https://b/2", "  ACME ", "backend   junior")))
                .hasMessageContaining("uq_ofertas_usuario_hash");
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
        sql(DUENA);
        assertThatThrownBy(() -> sql("""
                INSERT INTO cuentas_portales (usuario_id, portal, usuario_email, metodo_acceso, url_login, referencia_gestor_claves)
                VALUES (fn_propietario_inicial(), 'InfoJobs', 'yo@example.com', 'CONTRASENA', 'https://x', 'Bitwarden - InfoJobs')
                """)).hasMessageContaining("chk_cuentas_metodo_acceso");
    }

    @Test
    void elHashDeJavaCoincideConElDePostgres() throws Exception {
        String empresa = "  Ácme\tSoluciones  S.L. ";
        String titulo = "Desarrollador/a   BACKEND Junior";
        String portal = " InfoJobs";
        sql(DUENA);
        try (var ps = con.prepareStatement("""
                INSERT INTO ofertas (usuario_id, url_oferta, portal_origen, canal_envio, empresa, titulo_puesto,
                    perfil_asignado, idioma, cv_archivo, modalidad, score_compatibilidad,
                    desglose_score, probabilidad_llamada)
                VALUES (fn_propietario_inicial(), 'https://a/1', ?, 'PORTAL_INTERNO', ?, ?, 'DEV', 'ES', 'CV_Dev_ES.pdf',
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

    /** Shape of a BCrypt hash (not a real password). */
    private static final String BCRYPT = "$2a$12$" + "x".repeat(53);

    private static String usuario(String nombre, String hash) {
        return "INSERT INTO usuarios (nombre_usuario, nombre_visible, hash_contrasena) VALUES ('%s', 'Test', '%s')"
                .formatted(nombre, hash);
    }

    @Test
    void reapplyingTheSchemaKeepsTheUsers() throws Exception {
        sql(usuario("samuel", BCRYPT));
        sql("UPDATE usuarios SET es_admin = TRUE, activo = FALSE, nombre_visible = 'Editado'");
        for (int i = 0; i < 2; i++) {
            sql(schemaSql);
            sql("SET search_path TO career_radar");
        }
        try (Statement st = con.createStatement(); ResultSet rs = st.executeQuery("SELECT * FROM usuarios")) {
            rs.next();
            assertThat(rs.getString("nombre_usuario")).isEqualTo("samuel");
            assertThat(rs.getString("nombre_visible")).isEqualTo("Editado");
            assertThat(rs.getString("hash_contrasena")).isEqualTo(BCRYPT);
            assertThat(rs.getBoolean("es_admin")).isTrue();
            assertThat(rs.getBoolean("activo")).isFalse();
            assertThat(rs.next()).isFalse();
        }
    }

    // ------------------------------------------------------------------ Phase 6.5: one owner per row

    private static final List<String> TABLES_WITH_OWNER =
            List.of("cuentas_portales", "ofertas", "importaciones_hoja", "job_sources");

    /** Replaces the clean schema with the one production had before Phase 6.5. */
    private void olderDatabase() throws Exception {
        sql("DROP SCHEMA career_radar CASCADE");
        sql(Files.readString(Path.of("src/test/resources/db/schema-before-multiuser.sql")));
        sql("SET search_path TO career_radar");
    }

    private void migrate() throws Exception {
        sql(schemaSql);
        sql("SET search_path TO career_radar");
    }

    /** The same data as production: accounts, offers in several states, history and an imported sheet. */
    private void oldData() throws SQLException {
        sql("""
                INSERT INTO cuentas_portales (portal, usuario_email, metodo_acceso, url_login, referencia_gestor_claves)
                VALUES ('InfoJobs', 'yo@example.com', 'PASSWORD', 'https://x', 'Bitwarden - InfoJobs');
                INSERT INTO ofertas (url_oferta, portal_origen, canal_envio, empresa, titulo_puesto, perfil_asignado,
                    idioma, cv_archivo, modalidad, score_compatibilidad, desglose_score, probabilidad_llamada, cuenta_portal_id)
                SELECT 'https://a/' || n, 'InfoJobs', 'PORTAL_INTERNO', 'Acme ' || n, 'Backend Junior', 'DEV', 'ES',
                    'CV_Dev_ES.pdf', 'BARCELONA_HIBRIDO', 75, '{"rol":25}', 'MEDIA', (SELECT id FROM cuentas_portales)
                FROM generate_series(1, 3) AS n;
                UPDATE ofertas SET estado = 'APLICADA', fecha_aplicacion = NOW(), notas_usuario = 'nota' WHERE url_oferta = 'https://a/2';
                INSERT INTO historial_estados (oferta_id, estado_nuevo) SELECT id, 'DETECTADA' FROM ofertas;
                INSERT INTO historial_estados (oferta_id, estado_anterior, estado_nuevo)
                    SELECT id, 'DETECTADA', 'APLICADA' FROM ofertas WHERE estado = 'APLICADA';
                INSERT INTO importaciones_hoja (nombre_archivo, contenido, filas, nuevas, duplicadas, descartadas, estados_pasados)
                    VALUES ('hoja.csv', 'a,b', 1, 1, 0, 0, 0);
                UPDATE job_sources SET active = FALSE, last_status = 'OK', last_run_at = NOW() WHERE target = 'java junior';
                UPDATE categorias_config SET activa = (codigo <> 'IT');
                """);
    }

    private List<String> column(String query) throws SQLException {
        try (Statement st = con.createStatement(); ResultSet rs = st.executeQuery(query)) {
            List<String> values = new ArrayList<>();
            while (rs.next()) {
                values.add(rs.getString(1));
            }
            return values;
        }
    }

    /** Every row with its physical position and version (ctid, xmin): an UPDATE would change them even with equal values. */
    private List<String> rows(String table) throws SQLException {
        return column("SELECT ctid || ' ' || xmin || ' ' || (to_jsonb(t) - 'usuario_id') FROM " + table + " t ORDER BY ctid");
    }

    private Map<String, List<String>> everyRow() throws SQLException {
        Map<String, List<String>> all = new LinkedHashMap<>();
        for (String t : List.of("cuentas_portales", "ofertas", "historial_estados", "importaciones_hoja", "job_sources",
                "usuarios", "categorias_config", "dominios_bloqueados")) {
            all.put(t, rows(t));
            assertThat(all.get(t)).as(t).isNotEmpty();
        }
        return all;
    }

    @Test
    void migratingGivesEveryOldRowToSamuelWithoutTouchingIt() throws Exception {
        olderDatabase();
        // Samuel is neither the first user nor the first admin: the name decides.
        sql(usuario("otra", BCRYPT) + "; UPDATE usuarios SET es_admin = TRUE; " + usuario("samuel", BCRYPT));
        oldData();
        Map<String, List<String>> before = everyRow();

        for (int i = 0; i < 2; i++) {
            migrate();
            assertThat(everyRow()).isEqualTo(before);
            for (String t : TABLES_WITH_OWNER) {
                assertThat(column("SELECT DISTINCT u.nombre_usuario FROM " + t + " t JOIN usuarios u ON u.id = t.usuario_id"))
                        .as(t).containsExactly("samuel");
            }
        }
        // The switches as they were (IT off, the rest on), for each user.
        assertThat(column("SELECT u.nombre_usuario || ' ' || c.codigo FROM categorias_usuario c JOIN usuarios u ON u.id = c.usuario_id "
                + "WHERE NOT c.activa ORDER BY 1")).containsExactly("otra IT", "samuel IT");
        assertThat(contar("categorias_usuario")).isEqualTo(12);
        // The immutability triggers are still there.
        assertThatThrownBy(() -> sql("UPDATE importaciones_hoja SET filas = 9")).hasMessageContaining("no está permitido");
        assertThatThrownBy(() -> sql("DELETE FROM ofertas")).hasMessageContaining("no está permitido");
    }

    @Test
    void withoutSamuelTheOldRowsGoToTheFirstAdmin() throws Exception {
        olderDatabase();
        sql(usuario("ana", BCRYPT) + "; " + usuario("jefa", BCRYPT) + "; UPDATE usuarios SET es_admin = TRUE WHERE nombre_usuario = 'jefa'");
        oldData();
        migrate();
        assertThat(column("SELECT DISTINCT u.nombre_usuario FROM ofertas o JOIN usuarios u ON u.id = o.usuario_id")).containsExactly("jefa");
    }

    /** Created with their owner from the start: they never had to be migrated. */
    private static final String TABLES_BORN_WITH_OWNER = "'categorias_usuario', 'perfiles_candidato', 'habilidades_usuario'";

    @Test
    void anOlderDatabaseWithoutUsersWaitsForItsFirstAdmin() throws Exception {
        olderDatabase();
        sql("DROP TABLE usuarios"); // as it was before Phase 6.1
        oldData();
        migrate();
        String owned = "SELECT table_name FROM information_schema.columns WHERE table_schema = 'career_radar' "
                + "AND column_name = 'usuario_id' AND table_name NOT IN (" + TABLES_BORN_WITH_OWNER + ") ORDER BY 1";
        assertThat(column(owned)).isEmpty();
        assertThat(contar("ofertas")).isEqualTo(3);

        sql(usuario("ana", BCRYPT) + "; UPDATE usuarios SET es_admin = TRUE");
        migrate();
        assertThat(column(owned)).containsExactlyInAnyOrderElementsOf(TABLES_WITH_OWNER);
        assertThat(column("SELECT count(*) FROM ofertas WHERE usuario_id = fn_propietario_inicial()")).containsExactly("3");
        assertThat(contar("job_sources")).isEqualTo(63);
    }

    @Test
    void twoUsersCanHaveTheSameOfferPortalAndSearchButNotTwice() throws Exception {
        sql(usuario("samuel", BCRYPT) + "; " + usuario("ana", BCRYPT));
        String offer = oferta("https://a/1", "Acme", "Backend Junior").replace(DUENA, "");
        String account = "INSERT INTO cuentas_portales (usuario_id, portal, usuario_email, metodo_acceso, url_login, "
                + "referencia_gestor_claves) VALUES (" + ID_DUENA + ", 'InfoJobs', 'yo@example.com', 'PASSWORD', 'https://x', 'Bitwarden')";
        String search = "INSERT INTO job_sources (usuario_id, kind, target, location) VALUES (" + ID_DUENA + ", 'JOOBLE', 'panadero', NULL)";
        for (String user : List.of("samuel", "ana")) {
            sql(offer.replace("'duena'", "'" + user + "'"));
            sql(account.replace("'duena'", "'" + user + "'"));
            sql(search.replace("'duena'", "'" + user + "'"));
        }
        assertThat(contar("ofertas")).isEqualTo(2);
        assertThatThrownBy(() -> sql(offer.replace("'duena'", "'ana'"))).hasMessageContaining("uq_ofertas_usuario_url");
        assertThatThrownBy(() -> sql(offer.replace("'duena'", "'ana'").replace("https://a/1", "https://b/2").replace("Acme", " ACME ")))
                .hasMessageContaining("uq_ofertas_usuario_hash");
        assertThatThrownBy(() -> sql(account.replace("'duena'", "'ana'"))).hasMessageContaining("uq_cuentas_usuario_portal");
        assertThatThrownBy(() -> sql(search.replace("'duena'", "'ana'").replace("'panadero'", "' PANADERO '")))
                .hasMessageContaining("uq_job_sources_usuario");
    }

    @Test
    void everyNewRowMustSayWhoseItIs() throws Exception {
        sql(usuario("samuel", BCRYPT));
        sql("ALTER TABLE job_sources ALTER COLUMN usuario_id SET DEFAULT 1"); // left by a return to an older version
        migrate();
        assertThatThrownBy(() -> sql("INSERT INTO job_sources (kind, target) VALUES ('JOOBLE', 'x')")).hasMessageContaining("usuario_id");
        assertThatThrownBy(() -> sql("INSERT INTO job_sources (usuario_id, kind, target) VALUES (999, 'JOOBLE', 'x')"))
                .hasMessageContaining("job_sources_usuario_id_fkey");
        assertThat(column("SELECT table_name FROM information_schema.columns WHERE table_schema = 'career_radar' "
                + "AND column_name = 'usuario_id' AND is_nullable = 'NO' AND column_default IS NULL "
                + "AND table_name NOT IN (" + TABLES_BORN_WITH_OWNER + ")"))
                .containsExactlyInAnyOrderElementsOf(TABLES_WITH_OWNER);
    }

    @Test
    void aNewUserGetsTheirOwnCategoriesAndOnlyTheFirstOneGetsTheSearches() throws Exception {
        assertThat(contar("job_sources")).isZero();
        sql(usuario("samuel", BCRYPT));
        assertThat(contar("job_sources")).isEqualTo(63);
        sql("UPDATE categorias_usuario SET activa = FALSE WHERE codigo = 'DEV'");
        sql(usuario("ana", BCRYPT));
        assertThat(contar("job_sources")).isEqualTo(63);
        migrate(); // keeps what each one chose
        assertThat(column("SELECT u.nombre_usuario || ' ' || c.codigo FROM categorias_usuario c JOIN usuarios u ON u.id = c.usuario_id "
                + "WHERE NOT c.activa ORDER BY 1")).containsExactly("ana CALL_CENTER", "samuel CALL_CENTER", "samuel DEV");
        assertThat(contar("job_sources")).isEqualTo(63);
    }

    private static final String SKILLS = "SELECT u.nombre_usuario || ' ' || h.nombre || coalesce(' ' || h.solo_categorias::text, '') "
            + "FROM habilidades_usuario h JOIN usuarios u ON u.id = h.usuario_id ORDER BY h.nombre COLLATE \"C\"";
    private static final String SALARIES = "SELECT u.nombre_usuario || ' ' || concat_ws(' ', p.salario_referencia, p.ciudad, p.anos_experiencia, p.idiomas) "
            + "FROM perfiles_candidato p JOIN usuarios u ON u.id = p.usuario_id ORDER BY 1";

    @Test
    void migratingGivesSamuelTheProfileThatWasInTheCodeAndTheOthersAnEmptyOne() throws Exception {
        olderDatabase();
        sql(usuario("otra", BCRYPT) + "; UPDATE usuarios SET es_admin = TRUE; " + usuario("samuel", BCRYPT));
        migrate();
        assertThat(column(SALARIES)).containsExactly("otra ", "samuel Barcelona 2 {ES,EN}");
        assertThat(column(SKILLS)).containsExactly("samuel Docker", "samuel Excel {MOD_OPS,BACK_OFFICE}", "samuel Git",
                "samuel Google Sheets {MOD_OPS,BACK_OFFICE}", "samuel Java", "samuel Jira {BACK_OFFICE}", "samuel Linux",
                "samuel Maven", "samuel OSINT {MOD_OPS}", "samuel PostgreSQL", "samuel Python", "samuel SQL");
    }

    @Test
    void applyingTheSchemaAgainKeepsWhatEachUserChangedInTheirProfile() throws Exception {
        sql(usuario("samuel", BCRYPT));
        sql(usuario("ana", BCRYPT));
        assertThat(column(SALARIES)).containsExactly("ana ", "samuel Barcelona 2 {ES,EN}");
        sql("DELETE FROM habilidades_usuario WHERE nombre <> 'Java'");
        sql("UPDATE perfiles_candidato SET salario_referencia = NULL, ciudad = 'Girona', idiomas = NULL");
        migrate();
        assertThat(column(SKILLS)).containsExactly("samuel Java");
        assertThat(column(SALARIES)).containsExactly("ana Girona", "samuel Girona 2");
        assertThatThrownBy(() -> sql("INSERT INTO habilidades_usuario SELECT id, 'JAVA', NULL FROM usuarios WHERE nombre_usuario = 'samuel'"))
                .hasMessageContaining("uq_habilidades_usuario_nombre");
    }

    @Test
    void theProfileRejectsImpossibleValues() throws Exception {
        sql(usuario("samuel", BCRYPT));
        for (String wrong : List.of("salario_referencia = 0", "anos_experiencia = -1", "anos_experiencia = 61", "ciudad = ' '",
                "ciudad = 'Girona '", "idiomas = '{}'", "idiomas = '{FR}'")) {
            assertThatThrownBy(() -> sql("UPDATE perfiles_candidato SET " + wrong)).as(wrong).hasMessageContaining("chk_perfiles_");
        }
    }

    @Test
    void anOlderDatabaseAcceptsOffersInAnyCityAfterMigrating() throws Exception {
        olderDatabase();
        sql(usuario("samuel", BCRYPT));
        migrate();
        sql(oferta("https://a/1", "Acme", "Backend").replace("BARCELONA_HIBRIDO", "CIUDAD_HIBRIDO"));
        sql(oferta("https://a/2", "Acme", "Frontend"));
        assertThat(column("SELECT modalidad FROM ofertas ORDER BY id")).containsExactly("CIUDAD_HIBRIDO", "BARCELONA_HIBRIDO");
    }

    @Test
    void usuariosRejectsPlainTextSecrets() throws Exception {
        for (String malo : new String[] {"una-clave-en-texto-plano", "", BCRYPT + "x", "$2a$12$corto"}) {
            assertThatThrownBy(() -> sql(usuario("samuel", malo))).as(malo).hasMessageContaining("chk_usuarios_hash_bcrypt");
        }
        sql(usuario("samuel", BCRYPT));
        assertThatThrownBy(() -> sql("UPDATE usuarios SET hash_token_api = 'cr_un-token-sin-hash'"))
                .hasMessageContaining("chk_usuarios_token_sha256");
    }

    @Test
    void usuariosRejectsInvalidNames() throws Exception {
        for (String malo : new String[] {"Samuel", "../root", "a b", "a", "", ".oculto", "a/b", "josé"}) {
            assertThatThrownBy(() -> sql(usuario(malo, BCRYPT))).as(malo).hasMessageContaining("chk_usuarios_nombre_formato");
        }
        sql(usuario("ana.b_c-1", BCRYPT));
        assertThatThrownBy(() -> sql(usuario("ana.b_c-1", BCRYPT))).hasMessageContaining("usuarios_nombre_usuario_key");
    }

    @Test
    void usersCannotBeDeleted() throws Exception {
        sql(usuario("samuel", BCRYPT));
        assertThatThrownBy(() -> sql("DELETE FROM usuarios")).hasMessageContaining("no está permitido");
        assertThatThrownBy(() -> sql("TRUNCATE usuarios CASCADE")).hasMessageContaining("no está permitido");
        assertThat(contar("usuarios")).isEqualTo(1);
    }
}
