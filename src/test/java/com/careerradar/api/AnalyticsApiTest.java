package com.careerradar.api;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;

class AnalyticsApiTest extends PruebaApi {

    private long create(String json) throws Exception {
        String r = postJson("/api/ofertas", json).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return Long.parseLong(r.replaceAll(".*\"id\":(\\d+).*", "$1"));
    }

    private void move(long id, String state) throws Exception {
        patchJson("/api/ofertas/" + id + "/estado", "{\"estado\": \"" + state + "\"}").andExpect(status().isOk());
    }

    @Test
    void emptyDatabase() throws Exception {
        getUrl("/api/analytics")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalOffers").value(0))
                .andExpect(jsonPath("$.salaries.published").value(0))
                .andExpect(jsonPath("$.salaries.avgMin").isEmpty())
                .andExpect(jsonPath("$.funnel", hasSize(5)))
                .andExpect(jsonPath("$.funnel[0].n").value(0));
    }

    @Test
    void salariesOnlyFromPublishedFigures() throws Exception {
        create(ofertaIdeal("https://x.com/1"));                                    // 24.000 - 28.000 €
        create(oferta("https://x.com/2", "B", "Desarrollador Java Junior",
                "Java en Barcelona. Salario: 1.500 € brutos al mes.", "Barcelona")); // 18.000 (monthly x 12)
        create(oferta("https://x.com/3", "C", "Desarrollador Java", "Java en Barcelona", "Barcelona")); // hidden

        getUrl("/api/analytics")
                .andExpect(jsonPath("$.totalOffers").value(3))
                .andExpect(jsonPath("$.salaries.published").value(2))
                .andExpect(jsonPath("$.salaries.hidden").value(1))
                .andExpect(jsonPath("$.salaries.monthly").value(1))
                .andExpect(jsonPath("$.salaries.avgMin").value(21000))
                .andExpect(jsonPath("$.salaries.avgMax").value(23000))
                .andExpect(jsonPath("$.salaries.lowest").value(18000.0))
                .andExpect(jsonPath("$.salaries.highest").value(28000.0))
                .andExpect(jsonPath("$.salaries.ranges[0].key").value("FROM_18K_TO_21K"))
                .andExpect(jsonPath("$.salaries.ranges[1].key").value("FROM_24K_TO_28K"))
                .andExpect(jsonPath("$.weeklyHours[0].key").value("FROM_37_5_TO_40"))
                .andExpect(jsonPath("$.weeklyHours[1].key").value("NOT_SPECIFIED"))
                .andExpect(jsonPath("$.weeklyHours[1].n").value(2));
    }

    @Test
    void technologyRankingMarksYourStack() throws Exception {
        create(ofertaIdeal("https://x.com/1"));
        create(oferta("https://x.com/2", "B", "Desarrollador Java Junior", "Java y Kubernetes en Barcelona", "Barcelona"));

        getUrl("/api/analytics")
                .andExpect(jsonPath("$.technologies[0].name").value("Java"))
                .andExpect(jsonPath("$.technologies[0].n").value(2))
                .andExpect(jsonPath("$.technologies[0].inYourStack").value(true))
                .andExpect(jsonPath("$.technologies[?(@.name == 'Kubernetes')].inYourStack").value(false))
                .andExpect(jsonPath("$.technologies[?(@.name == 'Spring Boot')].inYourStack").value(false));
    }

    @Test
    void funnelCountsTheHighestStageEverReached() throws Exception {
        long a = create(ofertaIdeal("https://x.com/a"));
        long b = create(oferta("https://x.com/b", "Beta", "Desarrollador Java Junior", "Java en Barcelona", "Barcelona"));
        long c = create(oferta("https://x.com/c", "Gamma", "Técnico de Sistemas Junior", "Linux en Barcelona", "Barcelona"));
        create(oferta("https://x.com/d", "Delta", "Desarrollador Java", "Java en Barcelona", "Barcelona")); // never applied

        move(a, "APLICADA");
        move(a, "ENTREVISTA");
        move(a, "OFERTA");
        move(a, "CONTRATADO");
        move(b, "APLICADA");
        move(b, "PRUEBA_TECNICA");
        move(b, "DESCARTADA"); // still counts as having reached the technical test
        move(c, "APLICADA");

        getUrl("/api/analytics")
                .andExpect(jsonPath("$.funnel[0].key").value("DETECTED"))
                .andExpect(jsonPath("$.funnel[0].n").value(4))
                .andExpect(jsonPath("$.funnel[1].n").value(3))
                .andExpect(jsonPath("$.funnel[2].n").value(2))
                .andExpect(jsonPath("$.funnel[3].n").value(1))
                .andExpect(jsonPath("$.funnel[4].n").value(1))
                .andExpect(jsonPath("$.byProfile[?(@.key == 'DEV')].applied").value(2))
                .andExpect(jsonPath("$.byProfile[?(@.key == 'DEV')].advanceRate").value(100.0))
                .andExpect(jsonPath("$.byProfile[?(@.key == 'DEV')].hireRate").value(50.0))
                .andExpect(jsonPath("$.byProfile[?(@.key == 'IT')].advanceRate").value(0.0))
                .andExpect(jsonPath("$.byCompany", hasSize(3)))
                .andExpect(jsonPath("$.byCompany[?(@.key == 'Delta')]", hasSize(0)));
    }

    @Test
    void companiesAreGroupedIgnoringCaseAndSpaces() throws Exception {
        long a = create(oferta("https://x.com/1", "Acme", "Desarrollador Java Junior", "Java en Barcelona", "Barcelona"));
        long b = create(oferta("https://x.com/2", " ACME ", "Técnico de Sistemas Junior", "Linux en Barcelona", "Barcelona"));
        move(a, "APLICADA");
        move(b, "APLICADA");
        getUrl("/api/analytics")
                .andExpect(jsonPath("$.byCompany", hasSize(1)))
                .andExpect(jsonPath("$.byCompany[0].applied").value(2));
    }
}
