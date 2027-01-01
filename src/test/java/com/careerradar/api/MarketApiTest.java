package com.careerradar.api;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;

class MarketApiTest extends PruebaApi {

    private long create(String json) throws Exception {
        String r = postJson("/api/ofertas", json).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return Long.parseLong(r.replaceAll(".*\"id\":(\\d+).*", "$1"));
    }

    /** The offer as if it had entered Career Radar some days ago. */
    private void age(long id, int days) {
        jdbc.update("UPDATE ofertas SET fecha_deteccion = NOW() - make_interval(days => ?) WHERE id = ?", days, id);
    }

    @Test
    void emptyDatabase() throws Exception {
        getUrl("/api/market")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.since").isEmpty())
                .andExpect(jsonPath("$.totalOffers").value(0))
                .andExpect(jsonPath("$.jobGroups", hasSize(0)))
                .andExpect(jsonPath("$.weeks", hasSize(0)));
    }

    @Test
    void countsWhatTheAdsSayAndWhatTheyLeaveOut() throws Exception {
        create(ofertaIdeal("https://x.com/1")); // junior, hybrid, permanent, 24.000 - 28.000 €
        create(oferta("https://x.com/2", "B", "Técnico de Soporte", "Atención de incidencias. 100% remoto en España.", "España"));

        getUrl("/api/market")
                .andExpect(jsonPath("$.since").isNotEmpty())
                .andExpect(jsonPath("$.totalOffers").value(2))
                .andExpect(jsonPath("$.junior").value(1))
                .andExpect(jsonPath("$.remoteSpain").value(1))
                .andExpect(jsonPath("$.withSalary").value(1))
                .andExpect(jsonPath("$.noTechnology").value(1))
                .andExpect(jsonPath("$.technologies[?(@.name == 'Java')].n").value(1))
                .andExpect(jsonPath("$.technologies[?(@.name == 'Java')].inYourStack").value(true))
                .andExpect(jsonPath("$.contracts[?(@.key == 'INDEFINIDO')].n").value(1))
                .andExpect(jsonPath("$.contracts[?(@.key == 'NO_ESPECIFICADO')].n").value(1))
                .andExpect(jsonPath("$.portals[0].key").value("InfoJobs"))
                .andExpect(jsonPath("$.portals[0].n").value(2));
    }

    @Test
    void anAdCanBeSeveralKindsOfJobOrNone() throws Exception {
        create(oferta("https://x.com/1", "A", "Fraud & KYC Analyst", "Fraud investigations in Barcelona", "Barcelona"));
        create(oferta("https://x.com/2", "B", "Moderación de contenidos y fraude", "Barcelona", "Barcelona"));
        create(oferta("https://x.com/3", "C", "Desarrollador Python", "Python en Barcelona", "Barcelona"));

        getUrl("/api/market")
                .andExpect(jsonPath("$.jobGroups[*].key", contains("FRAUD", "CONTENT", "KYC"))) // most ads first
                .andExpect(jsonPath("$.jobGroups[*].n", contains(2, 1, 1)))
                .andExpect(jsonPath("$.otherJobs").value(1));
    }

    @Test
    void periodAndCategoryNarrowTheCountsButNotTheWeeks() throws Exception {
        create(ofertaIdeal("https://x.com/1"));
        age(create(oferta("https://x.com/2", "B", "Técnico de Sistemas Junior", "Linux en Barcelona", "Barcelona")), 15);
        age(create(oferta("https://x.com/3", "C", "Desarrollador Java", "Java en Barcelona", "Barcelona")), 60);
        age(create(oferta("https://x.com/4", "D", "Desarrollador Java Senior", "Java en Barcelona", "Barcelona")), 200);

        getUrl("/api/market?period=LAST_7_DAYS").andExpect(jsonPath("$.totalOffers").value(1));
        getUrl("/api/market").andExpect(jsonPath("$.totalOffers").value(2));
        getUrl("/api/market?period=LAST_3_MONTHS").andExpect(jsonPath("$.totalOffers").value(3));
        getUrl("/api/market?period=ALL").andExpect(jsonPath("$.totalOffers").value(4))
                .andExpect(jsonPath("$.weeks", hasSize(3))); // the last 12 weeks leave out the oldest one
        getUrl("/api/market?period=LAST_7_DAYS&category=IT")
                .andExpect(jsonPath("$.totalOffers").value(0))
                .andExpect(jsonPath("$.since").isNotEmpty())
                .andExpect(jsonPath("$.weeks", hasSize(3)))
                .andExpect(jsonPath("$.weeks[0].total").value(1))
                .andExpect(jsonPath("$.weeks[0].categories[0].key").value("DEV"));
        getUrl("/api/market?period=ALL&category=IT").andExpect(jsonPath("$.totalOffers").value(1));
    }

    @Test
    void discardedOffersStillCount() throws Exception {
        long id = create(ofertaIdeal("https://x.com/1"));
        patchJson("/api/ofertas/" + id + "/estado", "{\"estado\": \"DESCARTADA\"}").andExpect(status().isOk());
        getUrl("/api/market").andExpect(jsonPath("$.totalOffers").value(1));
    }

    @Test
    void wrongFiltersAreRejected() throws Exception {
        getUrl("/api/market?period=YESTERDAY").andExpect(status().isBadRequest());
        getUrl("/api/market?category=NOPE").andExpect(status().isBadRequest());
    }

    @Test
    void eachUserSeesOnlyTheirOwnMarket() throws Exception {
        create(ofertaIdeal("https://x.com/1"));
        crearUsuario("other", false);
        MockHttpSession other = (MockHttpSession) mvc.perform(post("/api/auth/login").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(login("other", CLAVE)))
                .andExpect(status().isOk()).andReturn().getRequest().getSession();

        mvc.perform(get("/api/market?period=ALL").session(other)).andExpect(status().isOk())
                .andExpect(jsonPath("$.since").isEmpty())
                .andExpect(jsonPath("$.totalOffers").value(0))
                .andExpect(jsonPath("$.weeks", hasSize(0)));
        mvc.perform(get("/api/market")).andExpect(status().isUnauthorized());
    }
}
