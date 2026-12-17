package com.careerradar.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

class DashboardTest extends PruebaApi {

    @Test
    void dashboardAndItsFilesAreServed() throws Exception {
        getUrl("/").andExpect(status().isOk());
        String html = getUrl("/index.html").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(html).contains("<meta charset=\"utf-8\">", "Cola de revisión", "Próximas features");
        for (String file : new String[] {"/css/app.css", "/js/main.js", "/js/api.js", "/js/dom.js", "/js/labels.js",
                "/js/charts.js", "/js/queue.js", "/js/analytics.js", "/js/accounts.js", "/js/settings.js", "/js/search.js", "/js/sheet.js", "/js/freshness.js"}) {
            getUrl(file).andExpect(status().isOk());
        }
    }

    @Test
    void queueRowsCarryWhatTheCardShows() throws Exception {
        postJson("/api/ofertas", ofertaIdeal("https://x.com/1")
                .replace("{", "{\"urlAplicacion\": \"https://x.com/apply/1\", ")).andExpect(status().isCreated());
        getUrl("/api/ofertas/cola")
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].urlAplicacion").value("https://x.com/apply/1"))
                .andExpect(jsonPath("$[0].borradorPresentacion").isEmpty())
                .andExpect(jsonPath("$[0].horasSemanales").value(40.0))
                .andExpect(jsonPath("$[0].tipoContrato").value("INDEFINIDO"))
                .andExpect(jsonPath("$[0].canalEnvio").value("PORTAL_INTERNO"));
    }
}
