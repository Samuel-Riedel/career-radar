package com.careerradar.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.careerradar.search.JobSource;
import com.careerradar.search.JobSourceRepository;
import com.careerradar.search.SearchRunner;

class SearchApiTest extends PruebaApi {

    @Autowired
    SearchRunner runner;
    @Autowired
    JobSourceRepository sources;

    @DynamicPropertySource
    static void fakeApis(DynamicPropertyRegistry r) {
        String url = FakeJobApis.INSTANCE.url();
        r.add("career-radar.search.delay-ms", () -> "0");
        r.add("career-radar.search.adzuna.base-url", () -> url);
        r.add("career-radar.search.adzuna.app-id", () -> "test-id");
        r.add("career-radar.search.adzuna.app-key", () -> "test-key");
        r.add("career-radar.search.jooble.base-url", () -> url);
        r.add("career-radar.search.jooble.api-key", () -> "test-jooble-key");
        r.add("career-radar.search.greenhouse.base-url", () -> url);
        r.add("career-radar.search.lever.base-url", () -> url);
        r.add("career-radar.search.getonbrd.base-url", () -> url);
        r.add("career-radar.search.infojobs.base-url", () -> url);
        r.add("career-radar.search.ashby.base-url", () -> url);
        r.add("career-radar.search.feinaactiva.url", () -> url + "/api/offers/offers-xml");
        r.add("career-radar.search.infojobs.client-id", () -> "ij-id");
        r.add("career-radar.search.infojobs.client-secret", () -> "ij-secret");
    }

    /** Only the test sources are active: the real seeded ones must never be called from tests. */
    private void onlySources(String... rows) {
        jdbc.update("UPDATE job_sources SET active = FALSE");
        for (int i = 0; i < rows.length; i += 3) {
            jdbc.update("INSERT INTO job_sources (usuario_id, kind, target, location) VALUES (fn_propietario_inicial(), ?, ?, ?) ON CONFLICT DO NOTHING",
                    rows[i], rows[i + 1], rows[i + 2]);
            jdbc.update("UPDATE job_sources SET active = TRUE WHERE kind = ? AND target = ? AND location IS NOT DISTINCT FROM ?",
                    rows[i], rows[i + 1], rows[i + 2]);
        }
    }

    @BeforeEach
    void resetRequests() {
        FakeJobApis.INSTANCE.requests.clear();
    }

    @Test
    void seededSourcesExistButTestsNeverCallThem() throws Exception {
        getUrl("/api/search/sources").andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(63)));
    }

    @Test
    void storesOffersFromEverySourceThroughTheNormalFilters() {
        onlySources("GREENHOUSE", "acme", null, "LEVER", "lodgify", null,
                "ADZUNA", "java junior", "Barcelona", "JOOBLE", "moderador", "Barcelona");

        SearchRunner.Summary s = runner.runAll();

        assertThat(s.created()).isEqualTo(4);
        assertThat(s.excluded()).isEqualTo(1);           // the Jooble offer copied from es.jobleads.com
        assertThat(s.skipped()).isEqualTo(2);            // New York and Lisbon
        assertThat(jdbc.queryForList("SELECT portal_origen FROM ofertas ORDER BY portal_origen", String.class))
                .containsExactly("Adzuna", "Greenhouse", "Jooble", "Lever");

        Map<String, Object> gh = jdbc.queryForMap("SELECT * FROM ofertas WHERE portal_origen = 'Greenhouse'");
        assertThat(gh.get("empresa")).isEqualTo("Acme");
        assertThat(gh.get("perfil_asignado")).isEqualTo("DEV");
        assertThat(gh.get("canal_envio")).isEqualTo("ATS_EXTERNO");
        assertThat(gh.get("tipo_contrato")).isEqualTo("INDEFINIDO");
        assertThat(gh.get("fecha_publicacion")).hasToString("2026-12-10");

        Map<String, Object> adzuna = jdbc.queryForMap("SELECT * FROM ofertas WHERE portal_origen = 'Adzuna'");
        assertThat(adzuna.get("titulo_puesto")).isEqualTo("Desarrollador Java Junior");
        // Adzuna's own salary estimate is never stored as if the offer published it
        assertThat(adzuna.get("salario_explicito")).isEqualTo(false);
        assertThat(adzuna.get("salario_min")).isNull();

        assertThat(jdbc.queryForObject("SELECT perfil_asignado FROM ofertas WHERE portal_origen = 'Lever'", String.class)).isEqualTo("IT");
        assertThat(jdbc.queryForObject("SELECT perfil_asignado FROM ofertas WHERE portal_origen = 'Jooble'", String.class)).isEqualTo("BACK_OFFICE");

        assertThat(jdbc.queryForList("SELECT last_status FROM job_sources WHERE active", String.class)).containsOnly("OK");
        assertThat(FakeJobApis.INSTANCE.requests).allMatch(r -> r.contains("UA=career-radar/"));
    }

    @Test
    void getOnBoardKeepsRemoteOrSpainAndReadsItsSeniority() {
        onlySources("GETONBRD", "qa", null);

        SearchRunner.Summary s = runner.runAll();

        assertThat(s.created()).isEqualTo(1);
        assertThat(s.skipped()).isEqualTo(1);              // on-site in Santiago de Chile
        Map<String, Object> o = jdbc.queryForMap("SELECT * FROM ofertas");
        assertThat(o.get("portal_origen")).isEqualTo("Get on Board");
        assertThat(o.get("empresa")).isEqualTo("Acme QA");
        assertThat(o.get("url_oferta")).isEqualTo("https://www.getonbrd.com/jobs/qa-junior-acme-remote");
        assertThat(o.get("perfil_asignado")).isEqualTo("IT");
        assertThat(o.get("nivel")).isEqualTo("JUNIOR");    // from Get on Board's own seniority
        assertThat(o.get("modalidad")).isEqualTo("REMOTO_INTERNACIONAL");
        assertThat(o.get("salario_explicito")).isEqualTo(false); // structured USD numbers are not used
        assertThat(o.get("fecha_publicacion")).hasToString("2025-12-10");
    }

    @Test
    void infoJobsUsesTheAppCredentialsAndItsPublishedConditions() {
        onlySources("INFOJOBS", "java junior", "barcelona"); // seeded source; capitalised names are unit-tested

        SearchRunner.Summary s = runner.runAll();

        assertThat(s.failedSources()).isZero();
        assertThat(s.created()).isEqualTo(1);
        assertThat(s.skipped()).isEqualTo(1);              // no company: nothing is invented
        assertThat(FakeJobApis.INSTANCE.requests).anyMatch(r -> r.startsWith("GET /api/9/offer?q=java+junior")
                && r.contains("province=barcelona"));
        Map<String, Object> o = jdbc.queryForMap("SELECT * FROM ofertas");
        assertThat(o.get("portal_origen")).isEqualTo("InfoJobs");
        assertThat(o.get("empresa")).isEqualTo("Acme Software SL");
        assertThat(o.get("canal_envio")).isEqualTo("PORTAL_INTERNO");
        assertThat(o.get("perfil_asignado")).isEqualTo("DEV");
        assertThat(o.get("nivel")).isEqualTo("JUNIOR");
        assertThat(o.get("modalidad")).isEqualTo("BARCELONA_HIBRIDO");
        assertThat(o.get("tipo_contrato")).isEqualTo("INDEFINIDO");
        assertThat(o.get("tipo_jornada")).isEqualTo("COMPLETA");
        assertThat(o.get("salario_explicito")).isEqualTo(true);
        assertThat(((java.math.BigDecimal) o.get("salario_min")).intValue()).isEqualTo(22000);
        assertThat(((java.math.BigDecimal) o.get("salario_max")).intValue()).isEqualTo(24000);
        assertThat(o.get("fecha_publicacion")).hasToString("2025-12-12");
    }

    @Test
    void ashbyKeepsListedOffersInSpainAndOnlyPublishedSalaries() {
        onlySources("ASHBY", "acmebcn", null);

        SearchRunner.Summary s = runner.runAll();

        assertThat(s.failedSources()).isZero();
        assertThat(s.created()).isEqualTo(2);                // Barcelona hybrid + remote Spain
        assertThat(s.skipped()).isEqualTo(1);                // New York; the unlisted one is never returned
        assertThat(jdbc.queryForList("SELECT url_oferta FROM ofertas", String.class))
                .doesNotContain("https://jobs.ashbyhq.com/acmebcn/2");
        Map<String, Object> bcn = jdbc.queryForMap("SELECT * FROM ofertas WHERE url_oferta LIKE '%/1'");
        assertThat(bcn.get("portal_origen")).isEqualTo("Ashby");
        assertThat(bcn.get("empresa")).isEqualTo("Acmebcn");
        assertThat(bcn.get("canal_envio")).isEqualTo("ATS_EXTERNO");
        assertThat(bcn.get("url_aplicacion")).isEqualTo("https://jobs.ashbyhq.com/acmebcn/1/application");
        assertThat(bcn.get("nivel")).isEqualTo("JUNIOR");
        assertThat(bcn.get("modalidad")).isEqualTo("BARCELONA_HIBRIDO");
        assertThat(bcn.get("salario_explicito")).isEqualTo(true);
        assertThat(((java.math.BigDecimal) bcn.get("salario_min")).intValue()).isEqualTo(26000);
        assertThat(bcn.get("fecha_publicacion")).hasToString("2025-12-11");
        // The company chose not to show this salary: it is not used.
        assertThat(jdbc.queryForObject("SELECT salario_explicito FROM ofertas WHERE url_oferta LIKE '%/4'", Boolean.class))
                .isFalse();
    }

    @Test
    void feinaActivaMatchesTitleWordsInTheMunicipalityAndAnnualisesTheMonthlySalary() {
        onlySources("FEINA_ACTIVA", "informat", "Barcelona", "FEINA_ACTIVA", "sistemes", "Barcelona");

        SearchRunner.Summary s = runner.runAll();

        assertThat(s.failedSources()).isZero();
        // One download for both searches.
        assertThat(FakeJobApis.INSTANCE.requests.stream().filter(r -> r.contains("/api/offers/offers-xml")).count()).isEqualTo(1);
        // FA1 (title, Barcelona) is created; S1 has no company so nothing is invented; FA2 is in Sabadell;
        // FA3 only mentions "informàtica" in the description.
        assertThat(jdbc.queryForList("SELECT url_oferta FROM ofertas", String.class))
                .containsExactly("https://feinaactiva.gencat.cat/search/offers/detail/FA1");
        Map<String, Object> o = jdbc.queryForMap("SELECT * FROM ofertas");
        assertThat(o.get("portal_origen")).isEqualTo("Feina Activa");
        assertThat(o.get("empresa")).isEqualTo("Empresa Sector Informàtica");
        assertThat(o.get("ubicacion")).isEqualTo("Barcelona");
        assertThat(o.get("modalidad")).isEqualTo("BARCELONA_PRESENCIAL");
        assertThat(o.get("tipo_contrato")).isEqualTo("INDEFINIDO");
        assertThat(o.get("tipo_jornada")).isEqualTo("COMPLETA");
        assertThat(o.get("nivel")).isEqualTo("JUNIOR");
        assertThat(o.get("salario_periodo_origen")).isEqualTo("MENSUAL");
        assertThat(((java.math.BigDecimal) o.get("salario_min")).intValue()).isEqualTo(21600);
        assertThat(((java.math.BigDecimal) o.get("salario_max")).intValue()).isEqualTo(24000);
        assertThat(o.get("fecha_publicacion")).hasToString("2026-12-10");
    }

    @Test
    void aPastedCareersLinkIsTurnedIntoTheBoardName() throws Exception {
        postJson("/api/search/sources", "{\"kind\": \"ASHBY\", \"target\": \"https://jobs.ashbyhq.com/Acme.Labs/abc-123\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.target").value("acme.labs"));
        postJson("/api/search/sources", "{\"kind\": \"GREENHOUSE\", \"target\": \"https://job-boards.greenhouse.io/newco/jobs/42\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.target").value("newco"));
        postJson("/api/search/sources", "{\"kind\": \"GREENHOUSE\", \"target\": \"https://boards.greenhouse.io/embed/job_board?for=embedco\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.target").value("embedco"));
        postJson("/api/search/sources", "{\"kind\": \"LEVER\", \"target\": \"https://jobs.lever.co/\"}")
                .andExpect(status().isBadRequest());
        postJson("/api/search/sources", "{\"kind\": \"ASHBY\", \"target\": \"a..b\"}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void getOnBoardSourcesIgnoreTheLocationField() throws Exception {
        postJson("/api/search/sources", "{\"kind\": \"GETONBRD\", \"target\": \"java junior\", \"location\": \"Barcelona\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.location").isEmpty());
    }

    @Test
    void runningAgainCreatesNothingNew() {
        onlySources("GREENHOUSE", "acme", null, "LEVER", "lodgify", null);
        assertThat(runner.runAll().created()).isEqualTo(2);
        SearchRunner.Summary second = runner.runAll();
        assertThat(second.created()).isZero();
        assertThat(second.duplicates()).isEqualTo(2);
        assertThat(contar("ofertas")).isEqualTo(2);
    }

    @Test
    void aRateLimitStopsThatSourceWithoutRetrying() {
        onlySources("GREENHOUSE", "ratelimited", null, "GREENHOUSE", "acme", null);
        SearchRunner.Summary s = runner.runAll();
        assertThat(s.failedSources()).isEqualTo(1);
        assertThat(s.created()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT last_status FROM job_sources WHERE target = 'ratelimited'", String.class)).isEqualTo("BLOCKED");
        assertThat(FakeJobApis.INSTANCE.requests.stream().filter(r -> r.contains("ratelimited")).count()).isEqualTo(1);
    }

    @Test
    void searchesLeftOutByALimitGoFirstNextTime() {
        onlySources("JOOBLE", "one", "Barcelona", "JOOBLE", "two", "Barcelona", "JOOBLE", "three", "Barcelona",
                "JOOBLE", "never", "Barcelona");
        jdbc.update("UPDATE job_sources SET last_status = 'OK', last_run_at = TIMESTAMP '2026-12-30 08:00:02' WHERE target = 'one'");
        jdbc.update("UPDATE job_sources SET last_status = 'OK', last_run_at = TIMESTAMP '2026-12-30 08:00:01' WHERE target = 'two'");
        jdbc.update("UPDATE job_sources SET last_status = 'BLOCKED', last_run_at = TIMESTAMP '2026-12-30 08:00:03' WHERE target = 'three'");

        assertThat(sources.activeOfEveryUser()).extracting(JobSource::target).containsExactly("never", "three", "two", "one");
        int owner = jdbc.queryForObject("SELECT fn_propietario_inicial()", Integer.class);
        assertThat(sources.activeOf(owner)).extracting(JobSource::target).containsExactly("never", "three", "two", "one");
    }

    @Test
    void inactiveSourcesAreNotCalled() {
        onlySources("GREENHOUSE", "acme", null);
        jdbc.update("UPDATE job_sources SET active = FALSE");
        assertThat(runner.runAll().sources()).isZero();
        assertThat(FakeJobApis.INSTANCE.requests).isEmpty();
    }

    @Test
    void sourcesCanBeAddedAndSwitchedOff() throws Exception {
        postJson("/api/search/sources", "{\"kind\": \"GREENHOUSE\", \"target\": \" Acme \", \"location\": \"ignored\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.target").value("acme"))
                .andExpect(jsonPath("$.location").isEmpty());
        postJson("/api/search/sources", "{\"kind\": \"GREENHOUSE\", \"target\": \"acme\"}").andExpect(status().isConflict());
        postJson("/api/search/sources", "{\"kind\": \"LEVER\", \"target\": \"../x\"}").andExpect(status().isBadRequest());
        postJson("/api/search/sources", "{\"kind\": \"INDEED\", \"target\": \"java\"}").andExpect(status().isBadRequest());
        postJson("/api/search/sources", "{\"kind\": \"ADZUNA\", \"target\": \"java\", \"password\": \"x\"}").andExpect(status().isBadRequest());

        int id = jdbc.queryForObject("SELECT id FROM job_sources WHERE target = 'acme'", Integer.class);
        patchJson("/api/search/sources/" + id, "{\"active\": false}").andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        patchJson("/api/search/sources/99999", "{\"active\": false}").andExpect(status().isNotFound());
    }

    private boolean running() {
        return runner.status(1).running();
    }

    @Test
    void manualRunStartsInTheBackground() throws Exception {
        onlySources("GREENHOUSE", "acme", null);
        postJson("/api/search/run", "").andExpect(status().isAccepted());
        for (int i = 0; i < 100 && running(); i++) {
            Thread.sleep(50);
        }
        assertThat(running()).isFalse();
        assertThat(contar("ofertas")).isEqualTo(1);
        getUrl("/api/search/status")
                .andExpect(jsonPath("$.lastSummary.created").value(1))
                .andExpect(jsonPath("$.keysConfigured.ADZUNA").value(true));
    }

    @Test
    void noConcurrentRuns() throws Exception {
        assertThat(runner.tryStart()).isTrue();
        try {
            postJson("/api/search/run", "").andExpect(status().isConflict());
        } finally {
            runner.runStarted();
        }
    }
}
