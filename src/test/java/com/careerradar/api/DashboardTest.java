package com.careerradar.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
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
                "/js/charts.js", "/js/queue.js", "/js/analytics.js", "/js/market.js", "/js/accounts.js", "/js/settings.js", "/js/search.js", "/js/sheet.js", "/js/freshness.js", "/js/users.js", "/js/profile.js"}) {
            getUrl(file).andExpect(status().isOk());
        }
    }

    @Test
    void theLoginPageIsPublicAndTheRestIsNot() throws Exception {
        String html = mvc.perform(get("/login.html")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(html).contains("autocomplete=\"username\"", "autocomplete=\"current-password\"", "role=\"alert\"", "Entrar");
        // The page has to work with public files only.
        for (String file : new String[] {"/js/login.js", "/css/app.css"}) {
            assertThat(html).contains(file.substring(1));
            mvc.perform(get(file)).andExpect(status().isOk());
        }
        assertThat(mvc.perform(get("/js/login.js")).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8))
                .doesNotContain("import ");
        mvc.perform(get("/")).andExpect(status().isFound()).andExpect(redirectedUrl("/login.html"));
        mvc.perform(get("/index.html")).andExpect(status().isFound()).andExpect(redirectedUrl("/login.html"));
        mvc.perform(get("/js/users.js")).andExpect(status().isUnauthorized());
    }

    @Test
    void theDashboardHasTheSessionAndUserSections() throws Exception {
        assertThat(text("/index.html")).contains("id=\"session\"");
        assertThat(text("/js/main.js")).contains("Cerrar sesión", "api.me()");
        assertThat(text("/js/api.js")).contains("X-XSRF-TOKEN", "/login.html");
        assertThat(text("/js/settings.js")).contains("myAccountPanel", "usersPanel",
                "Solo el administrador edita la lista común de dominios bloqueados");
        assertThat(text("/index.html")).contains("id=\"profile-warning\"");
        assertThat(text("/js/main.js")).contains("Tu perfil está vacío", "Rellenar mi perfil");
        assertThat(text("/js/profile.js")).contains("Mi perfil", "Guardar perfil", "no se recalculan");
        assertThat(text("/js/users.js")).contains("Mi cuenta", "Token de API (para Claude / scripts)", "no se volverá a mostrar", "Crear usuario");
    }

    private String text(String file) throws Exception {
        return getUrl(file).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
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
