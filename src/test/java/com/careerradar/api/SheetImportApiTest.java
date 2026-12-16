package com.careerradar.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.json.JsonMapper;

class SheetImportApiTest extends PruebaApi {

    private static final String HEADER = "Fecha de Aplicación,Categoría,Empresa,Puesto de Trabajo,¿Es Junior?,Modalidad,"
            + "Estado,Comentarios / Seguimiento,Plataforma,Link del Puesto\n";

    /** One row of each kind: new, applied, repeated in the file, blocked domain, alternative job, no category, bad link. */
    private static final String SHEET = "Resumen,,,,,,,,,\n,,,,,,,,,\n" + HEADER
            + "2026-12-11,Dev,Acme,Desarrollador Java Junior,Sí,Híbrido,Por aplicar,"
            + "\"Publicada 11/12/2026 en Barcelona. Java, Spring Boot, PostgreSQL, Docker y Git.\",Tecnoempleo,https://www.tecnoempleo.com/1\n"
            + "2026-12-10,IT,Beta,Técnico de soporte IT,Sí,Presencial,Aplicado,En Barcelona. Soporte a usuarios.,InfoJobs,https://www.infojobs.net/2\n"
            + "2026-12-11,Dev,Acme,Desarrollador Java Junior,Sí,Híbrido,Por aplicar,Otra vez,Tecnoempleo,https://www.tecnoempleo.com/1\n"
            + "2026-12-09,IT,Gamma,Técnico de sistemas,No,Remoto,Por aplicar,Remoto España,Talent.com,https://es.talent.com/3\n"
            + "2026-12-09,Out of the Box,Museu,Documentalista audiovisual,No,Presencial,Descartado,En Barcelona.,Domestika,https://www.domestika.org/4\n"
            + "2026-12-08,,Delta,Abogado mercantil,No,Presencial,Por aplicar,En Barcelona.,Indeed,https://es.indeed.com/5\n"
            + "2026-12-08,IT,Epsilon,Técnico IT,No,Presencial,Por aplicar,En Barcelona.,Indeed,Ver oferta\n";

    private String body(String content) {
        return JsonMapper.builder().build().writeValueAsString(Map.of("fileName", "hoja.csv", "content", content));
    }

    private void blockTalent() {
        jdbc.update("INSERT INTO dominios_bloqueados (dominio, motivo) VALUES ('talent.com', 'agregador')");
    }

    @Test
    void previewShowsWhatWouldHappenAndSavesNothing() throws Exception {
        blockTalent();
        postJson("/api/sheet/preview", body(SHEET))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows").value(7))
                .andExpect(jsonPath("$.newOffers").value(3))
                .andExpect(jsonPath("$.repeatedInFile").value(1))
                .andExpect(jsonPath("$.excluded").value(2))
                .andExpect(jsonPath("$.invalid").value(1))
                .andExpect(jsonPath("$.importId").doesNotExist())
                .andExpect(jsonPath("$.results[0].category").value("DEV"))
                .andExpect(jsonPath("$.results[0].outcome").value("NEW"))
                .andExpect(jsonPath("$.results[1].targetState").value("APLICADA"))
                .andExpect(jsonPath("$.results[2].outcome").value("REPEATED_IN_FILE"))
                .andExpect(jsonPath("$.results[3].reason").value("dominio bloqueado: talent.com"))
                .andExpect(jsonPath("$.results[4].category").value("EXPLORAR"))
                .andExpect(jsonPath("$.results[5].reason").value("sin categoría"))
                .andExpect(jsonPath("$.results[6].reason").value("El enlace no es una dirección web"));

        assertThat(contar("ofertas")).isZero();
        assertThat(contar("importaciones_hoja")).isZero();
    }

    @Test
    void importSavesTheOffersCopiesTheStatesAndKeepsTheFile() throws Exception {
        blockTalent();
        postJson("/api/sheet/import", body(SHEET))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.newOffers").value(3))
                .andExpect(jsonPath("$.statesApplied").value(2))
                .andExpect(jsonPath("$.importId").isNumber());

        assertThat(jdbc.queryForList("SELECT url_oferta FROM ofertas WHERE NOT importada_de_hoja")).isEmpty();
        assertThat(jdbc.queryForObject("SELECT estado FROM ofertas WHERE empresa = 'Beta'", String.class)).isEqualTo("APLICADA");
        assertThat(jdbc.queryForObject("SELECT perfil_asignado || ' ' || estado || ' ' || cv_archivo FROM ofertas WHERE empresa = 'Museu'",
                String.class)).isEqualTo("EXPLORAR DESCARTADA CV_Explorar_ES.pdf");
        assertThat(jdbc.queryForObject("SELECT fecha_publicacion::text FROM ofertas WHERE empresa = 'Acme'", String.class))
                .isEqualTo("2026-12-11");
        assertThat(jdbc.queryForObject("SELECT comentario FROM historial_estados h JOIN ofertas o ON o.id = h.oferta_id "
                + "WHERE o.empresa = 'Beta' AND h.estado_nuevo = 'APLICADA'", String.class))
                .isEqualTo("Estado copiado de tu hoja: Aplicado (fecha en la hoja: 2026-12-10)");
        // The exact file is kept, and that copy cannot be changed or deleted.
        assertThat(jdbc.queryForObject("SELECT contenido FROM importaciones_hoja", String.class)).isEqualTo(SHEET);
        assertThatThrownBy(() -> jdbc.update("DELETE FROM importaciones_hoja")).hasMessageContaining("no está permitido");
        assertThatThrownBy(() -> jdbc.update("UPDATE importaciones_hoja SET filas = 0")).hasMessageContaining("no está permitido");
        getUrl("/api/sheet/imports").andExpect(jsonPath("$", hasSize(1))).andExpect(jsonPath("$[0].newOffers").value(3));
    }

    @Test
    void importingTheSameSheetAgainAddsNothingAndKeepsYourProgress() throws Exception {
        postJson("/api/sheet/import", body(SHEET)).andExpect(jsonPath("$.newOffers").value(4));
        long acme = jdbc.queryForObject("SELECT id FROM ofertas WHERE empresa = 'Acme'", Long.class);
        // You moved Acme forward in the dashboard; the sheet still says "Por aplicar".
        patchJson("/api/ofertas/" + acme + "/estado", "{\"estado\": \"ENTREVISTA\"}").andExpect(status().isOk());

        postJson("/api/sheet/import", body(SHEET))
                .andExpect(jsonPath("$.newOffers").value(0))
                .andExpect(jsonPath("$.duplicates").value(4))
                .andExpect(jsonPath("$.statesApplied").value(0));
        assertThat(jdbc.queryForObject("SELECT estado FROM ofertas WHERE id = ?", String.class, acme)).isEqualTo("ENTREVISTA");
        assertThat(contar("importaciones_hoja")).isEqualTo(2);
    }

    @Test
    void aStateInTheSheetMovesAnOfferStillWaitingForReview() throws Exception {
        postJson("/api/ofertas", ofertaIdeal("https://www.tecnoempleo.com/1")).andExpect(status().isCreated());
        String applied = SHEET.replace(",Por aplicar,\"Publicada", ",Aplicado,\"Publicada");

        postJson("/api/sheet/import", body(applied))
                .andExpect(jsonPath("$.results[0].outcome").value("DUPLICATE"))
                .andExpect(jsonPath("$.results[0].stateApplies").value(true));
        assertThat(jdbc.queryForObject("SELECT estado || ' ' || importada_de_hoja FROM ofertas WHERE url_oferta = 'https://www.tecnoempleo.com/1'",
                String.class)).isEqualTo("APLICADA false");
    }

    @Test
    void theQueueCanHideOrShowOnlyTheSheetOffers() throws Exception {
        postJson("/api/ofertas", ofertaIdeal("https://acme.com/own")).andExpect(status().isCreated());
        postJson("/api/sheet/import", body(SHEET)).andExpect(status().isOk());

        getUrl("/api/ofertas/cola?hoja=EXCLUDE").andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].importadaDeHoja").value(false));
        getUrl("/api/ofertas/cola?hoja=ONLY").andExpect(jsonPath("$[*].importadaDeHoja", org.hamcrest.Matchers.everyItem(
                org.hamcrest.Matchers.is(true))));
        getUrl("/api/ofertas/cola?hoja=ONLY").andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    void aFileThatIsNotTheSheetIsRefused() throws Exception {
        postJson("/api/sheet/preview", body("hola,adios\n1,2\n"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", org.hamcrest.Matchers.containsString("Link del Puesto")));
        postJson("/api/sheet/import", "{\"fileName\": \"x.csv\", \"content\": \"\"}").andExpect(status().isBadRequest());
    }
}
