package com.careerradar.api;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Base de los tests de la API: base de datos limpia y carpeta de CVs vacía antes de cada test.
 * The helpers (getUrl, postJson...) act as a signed-in admin and send a valid CSRF token.
 */
@Import(BaseDatosDePrueba.class)
@SpringBootTest(properties = "career-radar.cvs.dir=" + PruebaApi.CARPETA_CVS)
@AutoConfigureMockMvc
abstract class PruebaApi {

    static final String CARPETA_CVS = "target/cvs-api-test";
    static final String ADMIN = "admin-test";
    /** Each user has their own folder, named after them. */
    static final String CVS_ADMIN = CARPETA_CVS + "/" + ADMIN;

    @Autowired
    MockMvc mvc;

    @Autowired
    DataSource dataSource;

    JdbcTemplate jdbc;

    static final String CLAVE = "clave-de-prueba-1";
    /** BCrypt of CLAVE at the lowest cost: the login is the real one, but does not slow every test down. */
    static final String HASH_CLAVE = new BCryptPasswordEncoder(4).encode(CLAVE);

    private MockHttpSession sesion;

    @BeforeEach
    void limpiar() throws Exception {
        BaseDatosDePrueba.recrearEsquema(dataSource);
        jdbc = new JdbcTemplate(dataSource);
        Path cvs = Path.of(CARPETA_CVS);
        if (Files.exists(cvs)) {
            try (Stream<Path> s = Files.walk(cvs)) {
                s.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            }
        }
        Files.createDirectories(Path.of(CVS_ADMIN));
        crearUsuario(ADMIN, true);
        sesion = (MockHttpSession) mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(login(ADMIN, CLAVE)))
                .andExpect(status().isOk()).andReturn().getRequest().getSession();
    }

    /** A user whose password is CLAVE; returns the id. */
    int crearUsuario(String nombre, boolean esAdmin) {
        return jdbc.queryForObject("INSERT INTO usuarios (nombre_usuario, nombre_visible, hash_contrasena, es_admin) "
                + "VALUES (?, ?, ?, ?) RETURNING id", Integer.class, nombre, nombre, HASH_CLAVE, esAdmin);
    }

    static String login(String usuario, String contrasena) {
        return "{\"nombreUsuario\": \"%s\", \"contrasena\": \"%s\"}".formatted(usuario, contrasena);
    }

    /** Any request, as the signed-in admin and with a CSRF token. */
    ResultActions comoAdmin(MockHttpServletRequestBuilder peticion) throws Exception {
        return mvc.perform(peticion.session(sesion).with(csrf()));
    }

    ResultActions postJson(String url, String json) throws Exception {
        return comoAdmin(post(url).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    ResultActions putJson(String url, String json) throws Exception {
        return comoAdmin(put(url).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    ResultActions patchJson(String url, String json) throws Exception {
        return comoAdmin(patch(url).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    ResultActions getUrl(String url) throws Exception {
        return comoAdmin(get(url));
    }

    long contar(String tabla) {
        return jdbc.queryForObject("SELECT count(*) FROM " + tabla, Long.class);
    }

    /** JSON de una oferta para POST /api/ofertas. */
    static String oferta(String url, String empresa, String titulo, String descripcion, String ubicacion) {
        return """
                {"url": "%s", "portalOrigen": "InfoJobs", "empresa": "%s", "titulo": "%s",
                 "descripcion": "%s", "ubicacion": "%s", "canalEnvio": "PORTAL_INTERNO"}
                """.formatted(url, empresa, titulo, descripcion, ubicacion);
    }

    /** Puntúa 100: junior, Barcelona híbrido, stack completo, condiciones explícitas. */
    static final String DESCRIPCION_IDEAL = "Buscamos un desarrollador junior para nuestro equipo en Barcelona (modelo híbrido). "
            + "Tecnologías: Java, Spring Boot, PostgreSQL, Docker, Git y Maven. Ofrecemos contrato indefinido, "
            + "jornada completa de 40 horas semanales y un salario de 24.000 - 28.000 € brutos anuales.";

    static String ofertaIdeal(String url) {
        return oferta(url, "Acme", "Desarrollador/a Backend Java Junior", DESCRIPCION_IDEAL, "Barcelona");
    }
}
