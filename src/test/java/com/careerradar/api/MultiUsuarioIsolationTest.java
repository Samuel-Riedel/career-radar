package com.careerradar.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.careerradar.auth.HashToken;
import com.careerradar.search.SearchRunner;
import com.jayway.jsonpath.JsonPath;

/**
 * Two users who share nothing but the blocked domains. A is the admin of {@link PruebaApi} (browser session),
 * who has data of every kind; B signs in with an API token. Being an admin gives no access to B's data either.
 */
class MultiUsuarioIsolationTest extends PruebaApi {

    private static final String ACCOUNT = """
            {"portal": "InfoJobs", "usuarioEmail": "%s", "metodoAcceso": "PASSWORD", "urlLogin": "https://www.infojobs.net",
             "referenciaGestorClaves": "Bitwarden - InfoJobs"}
            """;
    private static final String SHEET = "{\"fileName\": \"hoja.csv\", \"content\": \"Puesto,Empresa,Enlace,Estado\\n"
            + "Desarrollador Java Junior,Hoja SL,https://example.com/hoja,Aplicado\"}";

    @DynamicPropertySource
    static void fakeApis(DynamicPropertyRegistry r) {
        SearchApiTest.fakeApis(r);
    }

    @Autowired
    SearchRunner runner;

    private String tokenB;
    private int idB;
    private long offerA;
    private int accountA;
    private int sourceA;

    @BeforeEach
    void twoUsers() throws Exception {
        idB = crearUsuario("invitado", false);
        tokenB = HashToken.generar();
        jdbc.update("UPDATE usuarios SET hash_token_api = ? WHERE id = ?", HashToken.sha256Hex(tokenB), idB);

        accountA = JsonPath.read(body(postJson("/api/cuentas-portales", ACCOUNT.formatted("a@example.com"))
                .andExpect(status().isCreated())), "$.id");
        offerA = ((Number) JsonPath.read(body(postJson("/api/ofertas",
                ofertaIdeal("https://example.com/1").replace("{", "{\"cuentaPortalId\": " + accountA + ", "))
                .andExpect(status().isCreated())), "$.id")).longValue();
        for (String state : new String[] {"APLICADA", "ENTREVISTA", "CONTRATADO"}) {
            patchJson("/api/ofertas/" + offerA + "/estado", "{\"estado\": \"" + state + "\"}").andExpect(status().isOk());
        }
        sourceA = jdbc.queryForObject("SELECT min(id) FROM job_sources", Integer.class);
        jdbc.update("UPDATE job_sources SET last_run_at = NOW() WHERE id = ?", sourceA);
    }

    private static String body(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    private ResultActions asB(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("Authorization", "Bearer " + tokenB));
    }

    private ResultActions asB(MockHttpServletRequestBuilder request, String json) throws Exception {
        return asB(request.contentType(MediaType.APPLICATION_JSON).content(json));
    }

    @Test
    void offersAndTheirHistoryDoNotExistForTheOtherUser() throws Exception {
        String everyState = "/api/ofertas/cola?limite=200&estado=DETECTADA,LISTA_PARA_REVISAR,APLICADA,ENTREVISTA,CONTRATADO";
        getUrl(everyState).andExpect(jsonPath("$", hasSize(1)));
        asB(get(everyState)).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(0)));

        // The same answer as for an id that has never existed.
        for (long id : new long[] {offerA, 999_999}) {
            asB(get("/api/ofertas/" + id)).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.detail").value("No existe la oferta " + id));
            asB(patch("/api/ofertas/" + id + "/estado"), "{\"estado\": \"DESCARTADA\"}").andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.detail").value("No existe la oferta " + id));
        }
        getUrl("/api/ofertas/" + offerA).andExpect(jsonPath("$.resumen.estado").value("CONTRATADO"))
                .andExpect(jsonPath("$.historial", hasSize(4)));
    }

    /** Two people with the same profile must get the same score. */
    private void giveBTheProfileOfA() {
        jdbc.update("UPDATE perfiles_candidato SET (salario_referencia, ciudad, anos_experiencia, idiomas) = "
                + "(SELECT salario_referencia, ciudad, anos_experiencia, idiomas FROM perfiles_candidato WHERE usuario_id = ?) "
                + "WHERE usuario_id = ?", idA(), idB);
        jdbc.update("INSERT INTO habilidades_usuario (usuario_id, nombre, solo_categorias) "
                + "SELECT ?, nombre, solo_categorias FROM habilidades_usuario WHERE usuario_id = ?", idB, idA());
    }

    @Test
    void theSameOfferIsIndependentForEachUser() throws Exception {
        giveBTheProfileOfA();
        String offer = ofertaIdeal("https://example.com/1");
        // B cannot choose whose list to write into: in the body it is an unknown field, in the URL it is ignored.
        asB(post("/api/ofertas"), offer.replace("{", "{\"usuarioId\": 1, ")).andExpect(status().isBadRequest());
        assertThat(contar("ofertas")).isEqualTo(1);
        long offerB = ((Number) JsonPath.read(body(asB(post("/api/ofertas?usuarioId=1"), offer).andExpect(status().isCreated())), "$.id"))
                .longValue();
        assertThat(offerB).isNotEqualTo(offerA);
        asB(post("/api/ofertas"), offer).andExpect(status().isOk()).andExpect(jsonPath("$.resultado").value("DUPLICADA"))
                .andExpect(jsonPath("$.id").value(offerB));
        postJson("/api/ofertas", offer).andExpect(jsonPath("$.resultado").value("DUPLICADA")).andExpect(jsonPath("$.id").value(offerA));

        asB(patch("/api/ofertas/" + offerB + "/estado"), "{\"estado\": \"DESCARTADA\"}").andExpect(status().isOk());
        getUrl("/api/ofertas/" + offerA).andExpect(jsonPath("$.resumen.estado").value("CONTRATADO"));
        // Not even an admin sees another user's offer.
        getUrl("/api/ofertas/" + offerB).andExpect(status().isNotFound());
        // Same text and same profile: same score for both.
        assertThat(jdbc.queryForObject("SELECT count(DISTINCT (score_compatibilidad, desglose_score)) FROM ofertas", Integer.class)).isEqualTo(1);
    }

    @Test
    void analyticsAndFreshnessStartFromZero() throws Exception {
        String empty = body(asB(get("/api/analytics")).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalOffers").value(0))
                .andExpect(jsonPath("$.salaries.published").value(0))
                .andExpect(jsonPath("$.salaries.hidden").value(0))
                .andExpect(jsonPath("$.salaries.avgMin").value(nullValue()))
                .andExpect(jsonPath("$.funnel[4].n").value(0)));
        for (String list : new String[] {"byState", "contracts", "workdays", "weeklyHours", "levels", "callProbability",
                "technologies", "byCompany", "byProfile", "salaries.ranges", "salaries.byProfile"}) {
            assertThat(JsonPath.<java.util.List<?>>read(empty, "$." + list)).as(list).isEmpty();
        }
        getUrl("/api/analytics").andExpect(jsonPath("$.totalOffers").value(1)).andExpect(jsonPath("$.funnel[4].n").value(1));

        asB(get("/api/search/freshness")).andExpect(jsonPath("$.addedLast24h").value(0))
                .andExpect(jsonPath("$.lastSearchAt").value(nullValue()));
        getUrl("/api/search/freshness").andExpect(jsonPath("$.addedLast24h").value(1))
                .andExpect(jsonPath("$.lastSearchAt").isNotEmpty());
    }

    @Test
    void portalAccountsArePrivateAndCannotBeLinkedByOthers() throws Exception {
        asB(get("/api/cuentas-portales")).andExpect(jsonPath("$", hasSize(0)));
        asB(get("/api/cuentas-portales/" + accountA)).andExpect(status().isNotFound());
        asB(put("/api/cuentas-portales/" + accountA), ACCOUNT.formatted("b@example.com")).andExpect(status().isNotFound());
        asB(post("/api/ofertas"), ofertaIdeal("https://example.com/2").replace("{", "{\"cuentaPortalId\": " + accountA + ", "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("No existe la cuenta de portal " + accountA)));

        // Same portal, one account each.
        asB(post("/api/cuentas-portales"), ACCOUNT.formatted("b@example.com")).andExpect(status().isCreated());
        asB(post("/api/cuentas-portales"), ACCOUNT.formatted("b@example.com")).andExpect(status().isConflict());
        getUrl("/api/cuentas-portales").andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].usuarioEmail").value("a@example.com"));
    }

    @Test
    void eachUserTurnsTheirOwnCategoriesOnAndOff() throws Exception {
        asB(patch("/api/categorias/DEV"), "{\"activa\": false}").andExpect(jsonPath("$.activa").value(false));
        asB(get("/api/categorias")).andExpect(jsonPath("$[?(@.codigo == 'DEV')].activa").value(false));
        getUrl("/api/categorias").andExpect(jsonPath("$[?(@.codigo == 'DEV')].activa").value(true));

        asB(post("/api/ofertas"), ofertaIdeal("https://example.com/2")).andExpect(jsonPath("$.resultado").value("EXCLUIDA"));
        getUrl("/api/ofertas/cola?estado=CONTRATADO").andExpect(jsonPath("$", hasSize(1)));
        patchJson("/api/categorias/DEV", "{\"activa\": false}").andExpect(status().isOk());
        getUrl("/api/ofertas/cola?estado=CONTRATADO").andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void sheetsAreImportedIntoTheListOfWhoeverSendsThem() throws Exception {
        postJson("/api/sheet/import", SHEET).andExpect(status().isOk()).andExpect(jsonPath("$.newOffers").value(1));
        asB(get("/api/sheet/imports")).andExpect(jsonPath("$", hasSize(0)));
        // A already has that offer; for B it is new.
        postJson("/api/sheet/preview", SHEET).andExpect(jsonPath("$.duplicates").value(1));
        asB(post("/api/sheet/preview"), SHEET).andExpect(jsonPath("$.newOffers").value(1));
        asB(post("/api/sheet/import"), SHEET).andExpect(jsonPath("$.newOffers").value(1)).andExpect(jsonPath("$.statesApplied").value(1));
        asB(get("/api/sheet/imports")).andExpect(jsonPath("$", hasSize(1)));
        getUrl("/api/sheet/imports").andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void searchSourcesArePrivate() throws Exception {
        asB(get("/api/search/sources")).andExpect(jsonPath("$", hasSize(0)));
        asB(patch("/api/search/sources/" + sourceA), "{\"active\": false}").andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT active FROM job_sources WHERE id = ?", Boolean.class, sourceA)).isTrue();

        String search = "{\"kind\": \"ADZUNA\", \"target\": \"java junior\", \"location\": \"Barcelona\"}"; // A has it too
        asB(post("/api/search/sources"), search).andExpect(status().isCreated()).andExpect(jsonPath("$.userId").doesNotExist());
        asB(post("/api/search/sources"), search).andExpect(status().isConflict());
        getUrl("/api/search/sources").andExpect(jsonPath("$", hasSize(63)));
    }

    /** Only these sources are active: rows of (user id, kind, target, location). */
    private void onlySources(Object[]... rows) {
        jdbc.update("UPDATE job_sources SET active = FALSE");
        for (Object[] row : rows) {
            jdbc.update("INSERT INTO job_sources (usuario_id, kind, target, location) VALUES (?, ?, ?, ?) ON CONFLICT DO NOTHING", row);
            jdbc.update("UPDATE job_sources SET active = TRUE WHERE usuario_id = ? AND kind = ? AND target = ? "
                    + "AND location IS NOT DISTINCT FROM ?", row);
        }
        FakeJobApis.INSTANCE.requests.clear();
    }

    private int offersOf(int user) {
        return jdbc.queryForObject("SELECT count(*) FROM ofertas WHERE usuario_id = ? AND portal_origen <> 'InfoJobs'", Integer.class, user);
    }

    private int idA() {
        return jdbc.queryForObject("SELECT id FROM usuarios WHERE nombre_usuario = ?", Integer.class, ADMIN);
    }

    @Test
    void aSearchTwoUsersShareIsAskedForOnlyOnce() {
        giveBTheProfileOfA();
        onlySources(new Object[] {idA(), "ADZUNA", "panadero java", "Barcelona"},
                new Object[] {idB, "ADZUNA", " Panadero JAVA ", "barcelona"},
                new Object[] {idB, "GREENHOUSE", "acme", null});

        SearchRunner.Summary total = runner.runAll();

        assertThat(FakeJobApis.INSTANCE.requests.stream().filter(r -> r.contains("/adzuna") || r.contains("app_key"))).hasSize(1);
        assertThat(FakeJobApis.INSTANCE.requests).hasSize(2);
        assertThat(total.sources()).isEqualTo(3);
        // Each one has their own copy of the shared offer, with its history and, having the same profile, the same score.
        assertThat(offersOf(idA())).isEqualTo(1);
        assertThat(offersOf(idB)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(DISTINCT (score_compatibilidad, desglose_score)) FROM ofertas "
                + "WHERE portal_origen = 'Adzuna'", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM ofertas o JOIN historial_estados h ON h.oferta_id = o.id "
                + "WHERE o.portal_origen = 'Adzuna'", Integer.class)).isEqualTo(2);
        // The counters are written in the row of each user, and each one sees their own totals.
        assertThat(jdbc.queryForList("SELECT last_status || last_created FROM job_sources WHERE kind = 'ADZUNA' AND active", String.class))
                .containsExactly("OK1", "OK1");
        assertThat(runner.status(idA()).lastSummary().created()).isEqualTo(1);
        assertThat(runner.status(idB).lastSummary().created()).isEqualTo(2);
    }

    @Test
    void aSharedSearchRespectsTheCategoriesOfEachUser() {
        onlySources(new Object[] {idA(), "ADZUNA", "panadero java", "Barcelona"}, new Object[] {idB, "ADZUNA", "panadero java", "Barcelona"});
        jdbc.update("UPDATE categorias_usuario SET activa = FALSE WHERE usuario_id = ?", idB);
        runner.runAll();
        assertThat(offersOf(idA())).isEqualTo(1);
        assertThat(offersOf(idB)).isZero();
        assertThat(jdbc.queryForObject("SELECT last_message FROM job_sources WHERE active AND usuario_id = ?", String.class, idB))
                .contains("categoría desactivada");
    }

    @Test
    void aFailedSharedSearchIsNotRepeatedForTheNextUser() {
        onlySources(new Object[] {idA(), "GREENHOUSE", "ratelimited", null}, new Object[] {idB, "GREENHOUSE", "ratelimited", null});
        assertThat(runner.runAll().failedSources()).isEqualTo(2);
        assertThat(FakeJobApis.INSTANCE.requests).hasSize(1);
        assertThat(jdbc.queryForList("SELECT last_status FROM job_sources WHERE active", String.class)).containsExactly("BLOCKED", "BLOCKED");
    }

    @Test
    void theSourcesOfADeactivatedUserAreNotRun() {
        onlySources(new Object[] {idB, "GREENHOUSE", "acme", null});
        jdbc.update("UPDATE usuarios SET activo = FALSE WHERE id = ?", idB);
        assertThat(runner.runAll().sources()).isZero();
        assertThat(FakeJobApis.INSTANCE.requests).isEmpty();
    }

    @Test
    void searchNowRunsOnlyTheSourcesOfANormalUserAndEveryoneFromAnAdmin() throws Exception {
        onlySources(new Object[] {idA(), "LEVER", "lodgify", null}, new Object[] {idB, "GREENHOUSE", "acme", null});

        asB(post("/api/search/run")).andExpect(status().isAccepted());
        waitForTheRun();
        assertThat(offersOf(idA())).isZero();
        assertThat(offersOf(idB)).isEqualTo(1);
        asB(get("/api/search/status")).andExpect(jsonPath("$.lastSummary.sources").value(1)).andExpect(jsonPath("$.lastSummary.created").value(1));

        postJson("/api/search/run", "").andExpect(status().isAccepted());
        waitForTheRun();
        assertThat(offersOf(idA())).isEqualTo(1);
        // A's offers do not show in B's totals.
        asB(get("/api/search/status")).andExpect(jsonPath("$.lastSummary.sources").value(1)).andExpect(jsonPath("$.lastSummary.created").value(0));
        getUrl("/api/search/status").andExpect(jsonPath("$.lastSummary.created").value(1));
    }

    private void waitForTheRun() throws InterruptedException {
        for (int i = 0; i < 100 && runner.status(idB).running(); i++) {
            Thread.sleep(50);
        }
        assertThat(runner.status(idB).running()).isFalse();
    }

    @Test
    void theCityOfEachUserDecidesTheWorkMode() throws Exception {
        jdbc.update("UPDATE perfiles_candidato SET ciudad = 'Zaragoza', anos_experiencia = 6, idiomas = '{ES}' WHERE usuario_id = ?", idB);
        String offer = ofertaIdeal("https://example.com/zaragoza").replace("Barcelona", "Zaragoza");
        asB(post("/api/ofertas"), offer).andExpect(status().isCreated());
        assertThat(jdbc.queryForObject("SELECT modalidad FROM ofertas WHERE usuario_id = ?", String.class, idB)).startsWith("CIUDAD_");
        String everyState = "&estado=DETECTADA,LISTA_PARA_REVISAR";
        asB(get("/api/ofertas/cola?modalidad=CIUDAD_PRESENCIAL,CIUDAD_HIBRIDO" + everyState)).andExpect(jsonPath("$", hasSize(1)));
        asB(get("/api/ofertas/cola?modalidad=BARCELONA_PRESENCIAL,BARCELONA_HIBRIDO" + everyState)).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void theSameOfferIsScoredWithTheProfileOfEachUser() throws Exception {
        String techPoints = "SELECT c->>'puntos' FROM ofertas o, jsonb_array_elements(desglose_score->'componentes') c "
                + "WHERE c->>'clave' = 'tecnologias' AND o.usuario_id = ? ORDER BY o.id";
        onlySources(new Object[] {idA(), "GREENHOUSE", "acme", null}, new Object[] {idB, "GREENHOUSE", "acme", null});
        runner.runAll();
        List<String> withEmptyProfile = jdbc.queryForList(techPoints, String.class, idB);
        assertThat(withEmptyProfile).containsExactly("10");
        assertThat(jdbc.queryForList(techPoints, String.class, idA())).isNotEqualTo(withEmptyProfile);
        asB(get("/api/analytics")).andExpect(jsonPath("$.technologies[?(@.inYourStack == true)]", hasSize(0)));

        // Changing the profile later does not touch the offers already saved.
        jdbc.update("INSERT INTO habilidades_usuario (usuario_id, nombre) VALUES (?, 'Java')", idB);
        runner.runAll();
        assertThat(jdbc.queryForList(techPoints, String.class, idB)).isEqualTo(withEmptyProfile);
        asB(get("/api/analytics")).andExpect(jsonPath("$.technologies[?(@.name == 'Java')].inYourStack").value(true));
    }

    @Test
    void eachUserGetsOnlyTheirOwnCvs() throws Exception {
        Files.writeString(Path.of(CVS_ADMIN, "CV_Dev_ES.pdf"), "%PDF-1.7 of A");
        Files.writeString(Path.of(CVS_ADMIN, "CV_IT_ES.pdf"), "%PDF-1.7 only A");
        Files.writeString(Files.createDirectories(Path.of(CARPETA_CVS, "invitado")).resolve("CV_Dev_ES.pdf"), "%PDF-1.7 of B");
        Files.writeString(Path.of(CARPETA_CVS, "CV_IT_EN.pdf"), "%PDF-1.7 in nobody's folder");

        getUrl("/api/cvs/CV_Dev_ES.pdf").andExpect(content().string("%PDF-1.7 of A"));
        asB(get("/api/cvs/CV_Dev_ES.pdf")).andExpect(content().string("%PDF-1.7 of B"));
        asB(get("/api/cvs/CV_IT_ES.pdf")).andExpect(status().isNotFound());
        asB(get("/api/cvs")).andExpect(jsonPath("$[?(@.available == true)]", hasSize(1)));
        getUrl("/api/cvs/CV_IT_EN.pdf").andExpect(status().isNotFound());
        asB(get("/api/cvs/CV_IT_EN.pdf")).andExpect(status().isNotFound());
    }
}
