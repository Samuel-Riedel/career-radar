package com.careerradar.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.careerradar.auth.HashToken;

/** GET and PUT /api/perfil. The admin is the initial user (full profile); "invitado" starts with an empty one. */
class ProfileApiTest extends PruebaApi {

    private static final String EMPTY = "{\"idiomas\": [], \"habilidades\": []}";

    private int guest;
    private String token;

    @BeforeEach
    void guest() {
        guest = crearUsuario("invitado", false);
        token = HashToken.generar();
        jdbc.update("UPDATE usuarios SET hash_token_api = ? WHERE id = ?", HashToken.sha256Hex(token), guest);
    }

    private ResultActions asGuest(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("Authorization", "Bearer " + token));
    }

    private ResultActions save(String json) throws Exception {
        return asGuest(put("/api/perfil").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String skills(String json) {
        return "{\"idiomas\": [], \"habilidades\": [" + json + "]}";
    }

    /** Everything stored about the profiles, except when it was last saved. */
    private List<Map<String, Object>> stored(int user) {
        return jdbc.queryForList("SELECT p.salario_referencia, p.ciudad, p.anos_experiencia, p.idiomas::text AS idiomas, h.nombre, "
                + "h.solo_categorias::text AS categorias FROM perfiles_candidato p LEFT JOIN habilidades_usuario h USING (usuario_id) "
                + "WHERE usuario_id = ? ORDER BY h.nombre", user);
    }

    private int admin() {
        return jdbc.queryForObject("SELECT id FROM usuarios WHERE nombre_usuario = ?", Integer.class, ADMIN);
    }

    @Test
    void needsASession() throws Exception {
        mvc.perform(get("/api/perfil")).andExpect(status().isUnauthorized());
    }

    @Test
    void aNewUserHasAnEmptyProfileAndFillsItIn() throws Exception {
        List<Map<String, Object>> adminBefore = stored(admin());
        asGuest(get("/api/perfil")).andExpect(status().isOk()).andExpect(jsonPath("$.vacio").value(true))
                .andExpect(jsonPath("$.ciudad").isEmpty()).andExpect(jsonPath("$.idiomas", empty()))
                .andExpect(jsonPath("$.habilidades", empty()));

        save("""
                {"salarioReferencia": 18000.50, "ciudad": "  Zaragoza ", "anosExperiencia": 6, "idiomas": ["CA", "ES", "ES"],
                 "habilidades": [{"nombre": "  cuidado   de mayores "}, {"nombre": "postgres", "soloCategorias": ["BACK_OFFICE", "DEV"]}]}
                """).andExpect(status().isOk());
        asGuest(get("/api/perfil")).andExpect(jsonPath("$.vacio").value(false))
                .andExpect(jsonPath("$.salarioReferencia").value(18000.5)).andExpect(jsonPath("$.ciudad").value("Zaragoza"))
                .andExpect(jsonPath("$.anosExperiencia").value(6)).andExpect(jsonPath("$.idiomas", contains("ES", "CA")))
                .andExpect(jsonPath("$.habilidades[*].nombre", contains("cuidado de mayores", "PostgreSQL")))
                .andExpect(jsonPath("$.habilidades[0].soloCategorias", empty()))
                .andExpect(jsonPath("$.habilidades[1].soloCategorias", contains("DEV", "BACK_OFFICE")));
        assertThat(stored(admin())).isEqualTo(adminBefore);

        // Everything can be emptied again; blank text is the same as not saying it.
        save("{\"ciudad\": \"  \", \"idiomas\": [], \"habilidades\": []}").andExpect(status().isOk())
                .andExpect(jsonPath("$.vacio").value(true));
        assertThat(stored(guest)).hasSize(1).first().satisfies(row -> assertThat(row.values()).containsOnlyNulls());
    }

    @Test
    void savingTheInitialProfileWithoutChangesLeavesItIdentical() throws Exception {
        jdbc.update("UPDATE perfiles_candidato SET salario_referencia = 12345.67 WHERE usuario_id = ?", admin());
        List<Map<String, Object>> before = stored(admin());
        MockHttpServletResponse shown = getUrl("/api/perfil").andExpect(jsonPath("$.vacio").value(false)).andReturn().getResponse();
        String sameAsShown = shown.getContentAsString().replaceAll(",\"vacio\":false", "");
        putJson("/api/perfil", sameAsShown).andExpect(status().isOk());
        assertThat(before).hasSize(12);
        assertThat(stored(admin())).isEqualTo(before);
    }

    @Test
    void rejectsWhatIsNotValidAndKeepsTheOldProfile() throws Exception {
        save("{\"ciudad\": \"Zaragoza\", \"idiomas\": [\"ES\"], \"habilidades\": [{\"nombre\": \"geriatría\"}]}").andExpect(status().isOk());
        List<Map<String, Object>> before = stored(guest);
        for (String bad : List.of(
                "{}", // an incomplete request must not wipe the skills
                "{\"idiomas\": []}",
                EMPTY.replace("{", "{\"usuarioId\": 1, "),
                EMPTY.replace("{", "{\"salarioReferencia\": 0, "),
                EMPTY.replace("{", "{\"salarioReferencia\": 123456789, "),
                EMPTY.replace("{", "{\"anosExperiencia\": -1, "),
                EMPTY.replace("{", "{\"anosExperiencia\": 61, "),
                EMPTY.replace("{", "{\"ciudad\": \"" + "a".repeat(101) + "\", "),
                EMPTY.replace("{", "{\"ciudad\": \"---\", "),
                "{\"idiomas\": [\"FR\"], \"habilidades\": []}",
                "{\"idiomas\": [null], \"habilidades\": []}",
                skills("null"),
                skills("{\"nombre\": \" \"}"),
                skills("{\"nombre\": \"...\"}"),
                skills("{\"nombre\": \"" + "a".repeat(61) + "\"}"),
                skills("{\"nombre\": \"Java\", \"soloCategorias\": [\"NADA\"]}"))) {
            save(bad).andExpect(status().isBadRequest());
        }
        assertThat(stored(guest)).isEqualTo(before);
    }

    @Test
    void theSameSkillWrittenInTwoWaysIsRepeated() throws Exception {
        for (String pair : List.of("postgres|PostgreSQL", "geriatría|Geriatria", "Excel|excel")) {
            String[] names = pair.split("\\|");
            save(skills("{\"nombre\": \"" + names[0] + "\"}, {\"nombre\": \"" + names[1] + "\"}")).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail", containsString("Habilidad repetida")));
        }
    }

    @Test
    void newOffersUseTheSavedProfileAndTheOldOnesStayAsTheyWere() throws Exception {
        asGuest(post("/api/ofertas").contentType(MediaType.APPLICATION_JSON)
                .content(ofertaIdeal("https://example.com/1"))).andExpect(status().isCreated());
        String row = "SELECT row_to_json(o)::text FROM ofertas o WHERE url_oferta = 'https://example.com/1'";
        String before = jdbc.queryForObject(row, String.class);

        save("{\"ciudad\": \"Barcelona\", \"anosExperiencia\": 2, \"idiomas\": [\"ES\"], \"habilidades\": [{\"nombre\": \"Java\"}, "
                + "{\"nombre\": \"Docker\"}, {\"nombre\": \"Git\"}]}").andExpect(status().isOk());
        asGuest(post("/api/ofertas").contentType(MediaType.APPLICATION_JSON)
                .content(ofertaIdeal("https://example.com/2").replace("Acme", "Otra"))).andExpect(status().isCreated());

        assertThat(jdbc.queryForObject(row, String.class)).isEqualTo(before);
        List<Integer> scores = jdbc.queryForList("SELECT score_compatibilidad FROM ofertas ORDER BY id", Integer.class);
        assertThat(scores).hasSize(2);
        assertThat(scores.get(1)).isGreaterThan(scores.get(0));
        asGuest(get("/api/ofertas/cola?estado=DETECTADA,LISTA_PARA_REVISAR")).andExpect(jsonPath("$", hasSize(2)));
    }
}
