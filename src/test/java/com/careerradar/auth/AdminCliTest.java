package com.careerradar.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Queue;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.logging.LogLevel;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.careerradar.api.BaseDatosDePrueba;

@Import(BaseDatosDePrueba.class)
@SpringBootTest(properties = "career-radar.cvs.dir=target/cvs-de-prueba-inexistente")
class AdminCliTest {

    private static final String CLAVE = "clave-de-prueba-1";

    @Autowired
    UsuarioRepositorio usuarios;
    @Autowired
    UsuarioServicio servicio;
    @Autowired
    PasswordEncoder encoder;
    @Autowired
    DataSource dataSource;

    private final ByteArrayOutputStream salida = new ByteArrayOutputStream();

    @BeforeEach
    void cleanDatabase() {
        BaseDatosDePrueba.recrearEsquema(dataSource);
    }

    /** Runs the command as if those lines were typed at the hidden prompts. */
    private int cli(String arg, String... tecleado) {
        Queue<String> lineas = new ArrayDeque<>(List.of(tecleado));
        return new AdminCli(usuarios, servicio, pregunta -> lineas.poll(),
                new PrintStream(salida, true, StandardCharsets.UTF_8)).run(new String[] {arg});
    }

    private String texto() {
        return salida.toString(StandardCharsets.UTF_8);
    }

    @Test
    void createsTheFirstAdmin() {
        assertThat(cli("--crear-admin=samuel", CLAVE, CLAVE)).isZero();
        Usuario u = usuarios.buscarPorNombreUsuario("samuel").orElseThrow();
        assertThat(u.esAdmin()).isTrue();
        assertThat(u.nombreVisible()).isEqualTo("Samuel");
        assertThat(encoder.matches(CLAVE, usuarios.hashContrasena(u.id()).orElseThrow())).isTrue();
        assertThat(texto()).contains("Administrador creado: samuel").doesNotContain(CLAVE);
    }

    @Test
    void creatingAnExistingUserDoesNotTouchTheirPassword() {
        cli("--crear-admin=samuel", CLAVE, CLAVE);
        assertThat(cli("--crear-admin=samuel", "otra-clave-123", "otra-clave-123")).isEqualTo(1);
        assertThat(texto()).contains("--cambiar-clave=samuel");
        assertThat(encoder.matches(CLAVE, usuarios.hashContrasena(1).orElseThrow())).isTrue();
    }

    @Test
    void changesAForgottenPassword() {
        cli("--crear-admin=samuel", CLAVE, CLAVE);
        assertThat(cli("--cambiar-clave=samuel", "otra-clave-123", "otra-clave-123")).isZero();
        assertThat(encoder.matches("otra-clave-123", usuarios.hashContrasena(1).orElseThrow())).isTrue();
        assertThat(cli("--cambiar-clave=nadie", CLAVE, CLAVE)).isEqualTo(1);
        assertThat(texto()).contains("No existe el usuario nadie");
    }

    @Test
    void savesNothingWhenThePasswordOrTheCommandIsWrong() {
        assertThat(cli("--crear-admin=samuel", CLAVE, "distinta-clave-1")).isEqualTo(1);
        assertThat(texto()).contains("no coinciden");
        assertThat(cli("--crear-admin=samuel", "corta", "corta")).isEqualTo(1);
        assertThat(cli("--crear-admin=samuel")).as("no input").isEqualTo(1);
        assertThat(cli("--crear-admin=samuel", CLAVE)).as("no confirmation").isEqualTo(1);
        assertThat(cli("--crear-admin=samuel", "clave-\uFFFD\uFFFD-rota", "clave-\uFFFD\uFFFD-rota")).isEqualTo(1);
        assertThat(cli("--crear-admin=../root", CLAVE, CLAVE)).isEqualTo(1);
        assertThat(cli("--crear-admin", CLAVE, CLAVE)).as("no name").isEqualTo(1);
        assertThat(texto()).contains("Uso: --crear-admin=<usuario>");
        assertThat(usuarios.listarTodos()).isEmpty();
    }

    @Test
    void recognisesItsCommandsEvenWithoutAName() {
        assertThat(AdminCli.esComando(new String[] {"--crear-admin=samuel"})).isTrue();
        assertThat(AdminCli.esComando(new String[] {"--crear-admin", "samuel"})).isTrue();
        assertThat(AdminCli.esComando(new String[] {"--cambiar-clave=samuel"})).isTrue();
        assertThat(AdminCli.esComando(new String[] {})).isFalse();
        assertThat(AdminCli.esComando(new String[] {"--server.port=8096"})).isFalse();
    }

    /** Inside the container the search is on and port 8095 is taken: the command must use neither. */
    @Test
    void itsContextHasNoWebServerAndNoScheduler() {
        // Fake database address: nothing connects here (and never to the one in .env).
        String[] args = {"--crear-admin=samuel", "--CAREER_RADAR_SEARCH_ENABLED=true",
                "--spring.datasource.url=jdbc:postgresql://127.0.0.1:9/none", "--career-radar.cvs.dir=target/none"};
        try (var contexto = AdminCli.abrirContexto(args)) {
            assertThat(contexto).isNotInstanceOf(WebServerApplicationContext.class);
            assertThat(contexto.getEnvironment().getProperty("career-radar.search.enabled")).isEqualTo("false");
            assertThat(contexto.getBeansOfType(ScheduledAnnotationBeanPostProcessor.class)).isEmpty();
            assertThat(contexto.getBean(UsuarioServicio.class)).isNotNull();
        } finally {
            // The command only logs errors, and that level is shared by the whole JVM: restore it for the other tests.
            LoggingSystem.get(getClass().getClassLoader()).setLogLevel(LoggingSystem.ROOT_LOGGER_NAME, LogLevel.INFO);
        }
    }
}
