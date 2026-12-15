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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/** Base de los tests de la API: base de datos limpia y carpeta de CVs vacía antes de cada test. */
@Import(BaseDatosDePrueba.class)
@SpringBootTest(properties = "career-radar.cvs.dir=" + PruebaApi.CARPETA_CVS)
@AutoConfigureMockMvc
abstract class PruebaApi {

    static final String CARPETA_CVS = "target/cvs-api-test";

    @Autowired
    MockMvc mvc;

    @Autowired
    DataSource dataSource;

    JdbcTemplate jdbc;

    @BeforeEach
    void limpiar() throws IOException {
        BaseDatosDePrueba.recrearEsquema(dataSource);
        jdbc = new JdbcTemplate(dataSource);
        Path cvs = Path.of(CARPETA_CVS);
        if (Files.exists(cvs)) {
            try (Stream<Path> s = Files.walk(cvs)) {
                s.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            }
        }
        Files.createDirectories(cvs);
    }

    ResultActions postJson(String url, String json) throws Exception {
        return mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    ResultActions putJson(String url, String json) throws Exception {
        return mvc.perform(put(url).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    ResultActions patchJson(String url, String json) throws Exception {
        return mvc.perform(patch(url).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    ResultActions getUrl(String url) throws Exception {
        return mvc.perform(get(url));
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
