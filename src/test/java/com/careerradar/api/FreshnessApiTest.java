package com.careerradar.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

import com.jayway.jsonpath.JsonPath;

/**
 * The small "last update" note: last search, next search and offers added in the last 24 hours.
 * The scheduler is on here, with a cron that cannot fire while the tests run (real sources must never be called).
 */
@TestPropertySource(properties = {"career-radar.search.enabled=true", "career-radar.search.cron=0 30 4 1 1 *"})
class FreshnessApiTest extends PruebaApi {

    private void offer(String url, String company, boolean fromSheet, String detectedAt) {
        jdbc.update("""
                INSERT INTO ofertas (usuario_id, url_oferta, portal_origen, canal_envio, empresa, titulo_puesto, perfil_asignado,
                    idioma, cv_archivo, modalidad, score_compatibilidad, desglose_score, probabilidad_llamada,
                    importada_de_hoja, fecha_deteccion)
                VALUES (fn_propietario_inicial(), ?, 'Adzuna', 'PORTAL_INTERNO', ?, 'Backend Junior', 'DEV', 'ES', 'CV_Dev_ES.pdf',
                    'BARCELONA_HIBRIDO', 70, '{}'::jsonb, 'MEDIA', ?, NOW() - CAST(? AS interval))
                """, url, company, fromSheet, detectedAt);
    }

    @Test
    void beforeAnySearchThereIsNoLastSearchButTheNextOneIsKnown() throws Exception {
        String body = getUrl("/api/search/freshness").andExpect(status().isOk())
                .andExpect(jsonPath("$.lastSearchAt").value(nullValue()))
                .andExpect(jsonPath("$.addedLast24h").value(0))
                .andReturn().getResponse().getContentAsString();
        LocalDateTime next = LocalDateTime.parse(JsonPath.read(body, "$.nextSearchAt"));
        assertThat(next).isAfter(LocalDateTime.now());
        assertThat(next).isBefore(LocalDateTime.now().plusYears(1).plusDays(1));
        assertThat(next.getMonthValue()).isEqualTo(1);
        assertThat(next.getDayOfMonth()).isEqualTo(1);
        assertThat(next.getHour()).isEqualTo(4);
        assertThat(next.getMinute()).isEqualTo(30);
    }

    @Test
    void countsOnlyOffersAddedInTheLast24HoursAndSaysHowManyCameFromTheSheet() throws Exception {
        offer("https://example.com/1", "Uno", false, "1 hour");
        offer("https://example.com/2", "Dos", true, "23 hours");
        offer("https://example.com/3", "Tres", false, "25 hours");
        jdbc.update("UPDATE job_sources SET last_run_at = TIMESTAMP '2026-12-17 08:01:21' WHERE id = (SELECT min(id) FROM job_sources)");

        getUrl("/api/search/freshness").andExpect(status().isOk())
                .andExpect(jsonPath("$.lastSearchAt").value("2026-12-17T08:01:21"))
                .andExpect(jsonPath("$.addedLast24h").value(2))
                .andExpect(jsonPath("$.addedFromSheetLast24h").value(1));
    }
}
