package com.careerradar.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

/** Login, roles, tokens and lockouts. Uses raw requests, not the signed-in helpers of PruebaApi. */
@Import(AuthApiTest.RelojDePrueba.class)
class AuthApiTest extends PruebaApi {

    /** A clock the tests move by hand, to go through the 15-minute lock without waiting. */
    static class Reloj extends Clock {
        private Instant ahora = Instant.parse("2026-12-29T10:00:00Z");

        void avanzar(Duration d) {
            ahora = ahora.plus(d);
        }

        @Override
        public Instant instant() {
            return ahora;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class RelojDePrueba {
        @Bean
        @Primary
        Reloj reloj() {
            return new Reloj();
        }
    }

    @Autowired
    Reloj reloj;

    /** After, not before: PruebaApi already signs in at the start of every test. */
    @AfterEach
    void forgetTheFailuresOfThisTest() {
        reloj.avanzar(Duration.ofHours(1));
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder r, String body) {
        return r.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private ResultActions entrar(String usuario, String clave) throws Exception {
        return mvc.perform(json(post("/api/auth/login"), login(usuario, clave)).with(csrf()));
    }

    private MockHttpSession sesionDe(String usuario, String clave) throws Exception {
        return (MockHttpSession) entrar(usuario, clave).andExpect(status().isOk()).andReturn().getRequest().getSession(false);
    }

    private static MockHttpServletRequestBuilder conToken(MockHttpServletRequestBuilder r, String token) {
        return r.header("Authorization", "Bearer " + token);
    }

    private String nuevoToken(MockHttpSession sesion) throws Exception {
        String body = mvc.perform(post("/api/auth/token").session(sesion).with(csrf())).andExpect(status().isOk())
                .andExpect(jsonPath("$.creadoEn").isNotEmpty()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.token");
    }

    @Test
    void healthIsPublicAndSaysNothingElse() throws Exception {
        mvc.perform(get("/api/health")).andExpect(status().isOk()).andExpect(content().json("{\"status\": \"UP\"}",
                org.springframework.test.json.JsonCompareMode.STRICT));
    }

    @Test
    void theApiAndTheCvsNeedASession() throws Exception {
        Files.writeString(Path.of(CVS_ADMIN, "CV_Dev_ES.pdf"), "%PDF-1.7 private");
        for (String url : new String[] {"/api/ofertas/cola", "/api/cvs", "/api/cvs/CV_Dev_ES.pdf", "/api/cuentas-portales",
                "/api/analytics", "/api/sheet/imports", "/api/search/sources", "/api/dominios-bloqueados", "/api/categorias",
                "/api/usuarios", "/api/auth/me", "/api/does-not-exist", "/js/main.js"}) {
            mvc.perform(get(url).accept(MediaType.APPLICATION_JSON)).andExpect(status().isUnauthorized())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.title").value("Unauthorized"))
                    .andExpect(jsonPath("$.status").value(401))
                    .andExpect(jsonPath("$.detail").value("Sesión requerida"));
        }
        // Also when the CSRF token is missing: what is missing first is the session.
        mvc.perform(post("/api/search/run")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/search/run").with(csrf())).andExpect(status().isUnauthorized());
        // A browser link to a CV is still the API: no redirect.
        mvc.perform(get("/api/cvs/CV_Dev_ES.pdf").accept(MediaType.TEXT_HTML)).andExpect(status().isUnauthorized());
    }

    @Test
    void pagesRedirectToTheLoginPage() throws Exception {
        for (String url : new String[] {"/", "/index.html"}) {
            mvc.perform(get(url)).andExpect(status().isFound()).andExpect(redirectedUrl("/login.html"));
        }
        mvc.perform(get("/css/app.css")).andExpect(status().isOk());
    }

    @Test
    void signsInAndSeesTheirAccount() throws Exception {
        entrar(" Admin-Test ", CLAVE).andExpect(status().isOk())
                .andExpect(jsonPath("$.nombreUsuario").value(ADMIN))
                .andExpect(jsonPath("$.esAdmin").value(true))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("$2a$"))));
        MockHttpSession s = sesionDe(ADMIN, CLAVE);
        mvc.perform(get("/api/auth/me").session(s)).andExpect(status().isOk())
                .andExpect(jsonPath("$.nombreUsuario").value(ADMIN))
                .andExpect(jsonPath("$.tieneTokenApi").value(false))
                .andExpect(jsonPath("$.tokenCreadoEn").isEmpty());
        assertThat(jdbc.queryForObject("SELECT ultimo_acceso IS NOT NULL FROM usuarios", Boolean.class)).isTrue();

        mvc.perform(post("/api/auth/logout").session(s).with(csrf())).andExpect(status().isNoContent())
                .andExpect(header().string("Set-Cookie", containsString("CAREER_RADAR_SESSION=; Path=/; Max-Age=0")));
        assertThat(s.isInvalid()).isTrue();
    }

    @Test
    void theSessionIdChangesWhenSigningIn() throws Exception {
        MockHttpSession antes = new MockHttpSession();
        String id = antes.getId();
        mvc.perform(json(post("/api/auth/login"), login(ADMIN, CLAVE)).session(antes).with(csrf())).andExpect(status().isOk());
        assertThat(antes.getId()).isNotEqualTo(id);
    }

    @Test
    void changesNeedTheCsrfTokenWithASession() throws Exception {
        MockHttpSession s = sesionDe(ADMIN, CLAVE);
        mvc.perform(post("/api/search/run").session(s)).andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value(containsString("CSRF")));
        mvc.perform(json(post("/api/auth/login"), login(ADMIN, CLAVE))).andExpect(status().isForbidden());
        // Only "Bearer" skips the check, not any Authorization header.
        mvc.perform(post("/api/search/run").session(s).header("Authorization", "Basic YTpi")).andExpect(status().isForbidden());
    }

    @Test
    void wrongUserAndWrongPasswordLookTheSame() throws Exception {
        crearUsuario("inactiva", false);
        jdbc.update("UPDATE usuarios SET activo = FALSE WHERE nombre_usuario = 'inactiva'");
        for (String[] c : new String[][] {{ADMIN, "otra-clave-123"}, {"nadie", CLAVE}, {"inactiva", CLAVE}, {ADMIN, "x".repeat(200)}}) {
            entrar(c[0], c[1]).andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.detail").value("Usuario o contraseña incorrectos"));
        }
        entrar("", CLAVE).andExpect(status().isBadRequest());
    }

    @Test
    void theSixthAttemptAfterFiveFailuresIsBlockedFor15Minutes() throws Exception {
        for (int i = 0; i < 5; i++) {
            entrar(ADMIN, "clave-equivocada").andExpect(status().isUnauthorized());
        }
        reloj.avanzar(Duration.ofMinutes(3));
        // Even with the right password.
        entrar(ADMIN, CLAVE).andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "720"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value(containsString("12 minutos")));
        reloj.avanzar(Duration.ofMinutes(12));
        entrar(ADMIN, CLAVE).andExpect(status().isOk());
    }

    @Test
    void theApiTokenWorksWithoutCookieOrCsrfUntilRevoked() throws Exception {
        jdbc.update("UPDATE job_sources SET active = FALSE"); // the run below must not call any real API
        MockHttpSession s = sesionDe(ADMIN, CLAVE);
        String token = nuevoToken(s);
        assertThat(jdbc.queryForObject("SELECT hash_token_api FROM usuarios", String.class)).doesNotContain(token).hasSize(64);
        mvc.perform(get("/api/auth/me").session(s)).andExpect(jsonPath("$.tieneTokenApi").value(true))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("cr_"))));

        mvc.perform(conToken(get("/api/ofertas/cola"), token)).andExpect(status().isOk());
        mvc.perform(conToken(post("/api/search/run"), token)).andExpect(status().is2xxSuccessful());

        String rotado = nuevoToken(s);
        mvc.perform(conToken(get("/api/ofertas/cola"), token)).andExpect(status().isUnauthorized());
        mvc.perform(conToken(get("/api/ofertas/cola"), rotado)).andExpect(status().isOk());

        mvc.perform(delete("/api/auth/token").session(s).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(conToken(get("/api/ofertas/cola"), rotado)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value(containsString("Token de API")));
    }

    @Test
    void aWrongTokenNeverFallsBackToTheSession() throws Exception {
        // It skips the CSRF check, so using the cookie here would open the door to forged requests.
        MockHttpSession s = sesionDe(ADMIN, CLAVE);
        for (int i = 0; i < 5; i++) {
            mvc.perform(conToken(post("/api/search/run").session(s), "cr_inventado")).andExpect(status().isUnauthorized());
        }
        entrar(ADMIN, CLAVE).andExpect(status().isTooManyRequests());
    }

    @Test
    void deactivatingAUserEndsTheirSessionAndToken() throws Exception {
        int id = crearUsuario("ana", false);
        MockHttpSession s = sesionDe("ana", CLAVE);
        String token = nuevoToken(s);
        patchJson("/api/usuarios/" + id, "{\"activo\": false}").andExpect(status().isOk())
                .andExpect(jsonPath("$.activo").value(false)).andExpect(jsonPath("$.tokenCreadoEn").isEmpty());

        mvc.perform(get("/api/ofertas/cola").session(s)).andExpect(status().isUnauthorized());
        assertThat(s.isInvalid()).isTrue();
        mvc.perform(conToken(get("/api/ofertas/cola"), token)).andExpect(status().isUnauthorized());
        entrar("ana", CLAVE).andExpect(status().isUnauthorized());
    }

    @Test
    void aNormalUserCannotManageUsersOrBlockedDomains() throws Exception {
        crearUsuario("ana", false);
        MockHttpSession s = sesionDe("ana", CLAVE);
        mvc.perform(get("/api/usuarios").session(s)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Solo un administrador puede hacer esto"));
        mvc.perform(json(post("/api/usuarios"), "{}").session(s).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(json(patch("/api/usuarios/1"), "{\"esAdmin\": true}").session(s).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(json(post("/api/dominios-bloqueados"), "{\"dominio\": \"x.com\"}").session(s).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(json(patch("/api/dominios-bloqueados/1"), "{\"activo\": false}").session(s).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(conToken(get("/api/usuarios"), nuevoToken(s))).andExpect(status().isForbidden());

        mvc.perform(get("/api/dominios-bloqueados").session(s)).andExpect(status().isOk());
        mvc.perform(get("/api/ofertas/cola").session(s)).andExpect(status().isOk());

        // A new role takes effect in the session that is already open.
        jdbc.update("UPDATE usuarios SET es_admin = TRUE WHERE nombre_usuario = 'ana'");
        mvc.perform(get("/api/usuarios").session(s)).andExpect(status().isOk());
    }

    @Test
    void theAdminCreatesAndEditsUsers() throws Exception {
        String ana = "{\"nombreUsuario\": \"ana\", \"nombreVisible\": \"Ana\", \"contrasenaInicial\": \"clave-inicial-1\", \"esAdmin\": false}";
        String body = postJson("/api/usuarios", ana).andExpect(status().isCreated()).andExpect(jsonPath("$.activo").value(true))
                .andReturn().getResponse().getContentAsString();
        int id = JsonPath.read(body, "$.id");
        assertThat(body).doesNotContain("$2a$", "contrasena", "hash");
        postJson("/api/usuarios", ana).andExpect(status().isConflict());
        postJson("/api/usuarios", ana.replace("\"ana\"", "\"../ana\"")).andExpect(status().isBadRequest());
        postJson("/api/usuarios", ana.replace("\"ana\"", "\"eva\"").replace("clave-inicial-1", "corta")).andExpect(status().isBadRequest());
        getUrl("/api/usuarios").andExpect(jsonPath("$", hasSize(2)))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("$2a$"))));

        MockHttpSession s = sesionDe("ana", "clave-inicial-1");
        patchJson("/api/usuarios/" + id, "{\"nombreVisible\": \"Ana B\", \"contrasenaNueva\": \"clave-cambiada-2\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.nombreVisible").value("Ana B"));
        mvc.perform(get("/api/auth/me").session(s)).andExpect(status().isUnauthorized());
        sesionDe("ana", "clave-cambiada-2");

        patchJson("/api/usuarios/" + id, "{\"nombreVisible\": \" \"}").andExpect(status().isBadRequest());
        patchJson("/api/usuarios/999", "{\"activo\": false}").andExpect(status().isNotFound());
        comoAdmin(delete("/api/usuarios/" + id)).andExpect(status().isMethodNotAllowed());
    }

    @Test
    void theLastActiveAdminStays() throws Exception {
        crearUsuario("ana", false);
        int admin = jdbc.queryForObject("SELECT id FROM usuarios WHERE es_admin", Integer.class);
        patchJson("/api/usuarios/" + admin, "{\"activo\": false}").andExpect(status().isConflict());
        patchJson("/api/usuarios/" + admin, "{\"esAdmin\": false}").andExpect(status().isConflict());
        getUrl("/api/usuarios").andExpect(status().isOk());
    }

    @Test
    void changingTheirOwnPasswordKeepsThisSessionAndEndsTheOthers() throws Exception {
        MockHttpSession aqui = sesionDe(ADMIN, CLAVE);
        MockHttpSession otra = sesionDe(ADMIN, CLAVE);
        String cambio = "{\"contrasenaActual\": \"%s\", \"contrasenaNueva\": \"%s\"}";
        mvc.perform(json(post("/api/auth/cambiar-clave"), cambio.formatted("no-es-esta-1", "clave-nueva-22")).session(aqui).with(csrf()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value("La contraseña actual no es correcta"));
        mvc.perform(json(post("/api/auth/cambiar-clave"), cambio.formatted(CLAVE, "corta")).session(aqui).with(csrf()))
                .andExpect(status().isBadRequest());
        mvc.perform(json(post("/api/auth/cambiar-clave"), cambio.formatted(CLAVE, "clave-nueva-22")).session(aqui).with(csrf()))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/auth/me").session(aqui)).andExpect(status().isOk());
        mvc.perform(get("/api/auth/me").session(otra)).andExpect(status().isUnauthorized());
        entrar(ADMIN, CLAVE).andExpect(status().isUnauthorized());
        entrar(ADMIN, "clave-nueva-22").andExpect(status().isOk());
    }
}
