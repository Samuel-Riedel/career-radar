package com.careerradar.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.careerradar.api.BaseDatosDePrueba;
import com.careerradar.servicio.Conflicto;
import com.careerradar.servicio.NoEncontrado;
import com.careerradar.servicio.PeticionInvalida;

import tools.jackson.databind.json.JsonMapper;

@Import(BaseDatosDePrueba.class)
@SpringBootTest(properties = "career-radar.cvs.dir=target/cvs-de-prueba-inexistente")
class UsuarioRepositorioTest {

    private static final String CLAVE = "clave-de-prueba-1";

    @Autowired
    UsuarioRepositorio usuarios;
    @Autowired
    UsuarioServicio servicio;
    @Autowired
    PasswordEncoder encoder;
    @Autowired
    DataSource dataSource;
    @Autowired
    JsonMapper json;

    private static UsuarioServicio.Cambios activo(boolean activo) {
        return new UsuarioServicio.Cambios(activo, null, null, null);
    }

    @BeforeEach
    void cleanDatabase() {
        BaseDatosDePrueba.recrearEsquema(dataSource);
    }

    @Test
    void createsAUserAndVerifiesItsPassword() {
        Usuario u = servicio.crear("samuel", " Samuel ", CLAVE, true);

        assertThat(u.nombreVisible()).isEqualTo("Samuel");
        assertThat(u.esAdmin()).isTrue();
        assertThat(u.activo()).isTrue();
        assertThat(u.creadoEn()).isNotNull();
        assertThat(u.ultimoAcceso()).isNull();
        assertThat(usuarios.buscarPorNombreUsuario("samuel")).contains(u);
        assertThat(usuarios.buscarPorNombreUsuario("nadie")).isEmpty();

        String hash = usuarios.hashContrasena(u.id()).orElseThrow();
        assertThat(hash).startsWith("$2a$12$");
        assertThat(encoder.matches(CLAVE, hash)).isTrue();
        assertThat(encoder.matches("otra-clave-123", hash)).isFalse();
    }

    @Test
    void hashesNeverAppearInToStringOrJson() {
        Usuario u = servicio.crear("samuel", "Samuel", CLAVE, true);
        String hashToken = HashToken.sha256Hex(HashToken.generar());
        usuarios.guardarHashToken(u.id(), hashToken);
        Usuario leido = usuarios.listarTodos().getFirst();

        assertThat(leido.toString() + json.writeValueAsString(leido))
                .contains("samuel")
                .doesNotContain(usuarios.hashContrasena(u.id()).orElseThrow(), hashToken, "hash");
    }

    @Test
    void rejectsBadNamesBadPasswordsAndDuplicates() {
        servicio.crear("samuel", "Samuel", CLAVE, true);
        assertThatThrownBy(() -> servicio.crear("samuel", "Otro", CLAVE, false)).isInstanceOf(Conflicto.class);
        assertThatThrownBy(() -> servicio.crear("Samuel", "Otro", CLAVE, false)).isInstanceOf(PeticionInvalida.class);
        assertThatThrownBy(() -> servicio.crear("ana", "Ana", "123456789", false)).hasMessageContaining("al menos 10");
        assertThatThrownBy(() -> servicio.crear("ana", "Ana", " ".repeat(12), false)).hasMessageContaining("al menos 10");
        // 40 characters but 80 bytes: BCrypt would only read the first 72.
        assertThatThrownBy(() -> servicio.crear("ana", "Ana", "ñ".repeat(40), false)).hasMessageContaining("demasiado larga");
        assertThat(usuarios.listarTodos()).hasSize(1);
    }

    @Test
    void changesThePassword() {
        Usuario u = servicio.crear("samuel", "Samuel", CLAVE, true);
        servicio.cambiarContrasena(u.id(), "clave-nueva-22");
        String hash = usuarios.hashContrasena(u.id()).orElseThrow();
        assertThat(encoder.matches("clave-nueva-22", hash)).isTrue();
        assertThat(encoder.matches(CLAVE, hash)).isFalse();
        assertThatThrownBy(() -> servicio.cambiarContrasena(999, "clave-nueva-22")).isInstanceOf(NoEncontrado.class);
    }

    @Test
    void rotatesAndRevokesTheApiToken() {
        Usuario u = servicio.crear("samuel", "Samuel", CLAVE, true);
        String primero = HashToken.generar();
        String segundo = HashToken.generar();
        assertThat(primero).matches("cr_[A-Za-z0-9_-]{43}").isNotEqualTo(segundo);

        usuarios.guardarHashToken(u.id(), HashToken.sha256Hex(primero));
        assertThat(usuarios.buscarActivoPorHashToken(HashToken.sha256Hex(primero)).orElseThrow().tokenCreadoEn()).isNotNull();

        usuarios.guardarHashToken(u.id(), HashToken.sha256Hex(segundo));
        assertThat(usuarios.buscarActivoPorHashToken(HashToken.sha256Hex(primero))).isEmpty();
        assertThat(usuarios.buscarActivoPorHashToken(HashToken.sha256Hex(segundo))).isPresent();

        usuarios.revocarToken(u.id());
        assertThat(usuarios.buscarActivoPorHashToken(HashToken.sha256Hex(segundo))).isEmpty();
        assertThat(usuarios.listarTodos().getFirst().tokenCreadoEn()).isNull();
    }

    @Test
    void sha256IsTheStandardOne() {
        // Published test vector for "abc" (FIPS 180-2).
        assertThat(HashToken.sha256Hex("abc")).isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void theTokenOfADeactivatedUserStopsWorking() {
        servicio.crear("samuel", "Samuel", CLAVE, true);
        Usuario ana = servicio.crear("ana", "Ana", CLAVE, false);
        String hash = HashToken.sha256Hex(HashToken.generar());
        usuarios.guardarHashToken(ana.id(), hash);
        servicio.actualizar(ana.id(), activo(false));
        assertThat(usuarios.buscarActivoPorHashToken(hash)).isEmpty();
        // Revoked for good: reactivating the user does not bring the old token back.
        servicio.actualizar(ana.id(), activo(true));
        assertThat(usuarios.buscarActivoPorHashToken(hash)).isEmpty();
    }

    @Test
    void recordsTheLastAccess() {
        Usuario u = servicio.crear("samuel", "Samuel", CLAVE, true);
        usuarios.registrarAcceso(u.id());
        assertThat(usuarios.buscarPorNombreUsuario("samuel").orElseThrow().ultimoAcceso()).isNotNull();
    }

    @Test
    void theLastActiveAdminCannotBeDeactivated() {
        Usuario samuel = servicio.crear("samuel", "Samuel", CLAVE, true);
        servicio.crear("ana", "Ana", CLAVE, false);
        assertThatThrownBy(() -> servicio.actualizar(samuel.id(), activo(false))).isInstanceOf(Conflicto.class);
        assertThat(usuarios.contarAdminsActivos()).isEqualTo(1);

        assertThatThrownBy(() -> servicio.actualizar(samuel.id(), new UsuarioServicio.Cambios(null, "Otro", false, null)))
                .isInstanceOf(Conflicto.class);
        // The whole change is undone, also the name.
        assertThat(usuarios.buscarPorId(samuel.id())).contains(samuel);

        Usuario eva = servicio.crear("eva", "Eva", CLAVE, true);
        servicio.actualizar(samuel.id(), activo(false));
        assertThatThrownBy(() -> servicio.actualizar(eva.id(), activo(false))).isInstanceOf(Conflicto.class);
        assertThat(usuarios.listarTodos()).extracting(Usuario::activo).containsExactly(false, true, true);
    }

    @Test
    void twoAdminsDeactivatedAtTheSameTimeLeaveOne() throws Exception {
        for (int i = 0; i < 10; i++) {
            BaseDatosDePrueba.recrearEsquema(dataSource);
            // Any BCrypt-shaped hash: hashing for real 20 times would only make the test slow.
            String hash = "$2a$12$" + "x".repeat(53);
            Usuario a = usuarios.crear("admin-a", "A", hash, true);
            Usuario b = usuarios.crear("admin-b", "B", hash, true);
            try (var hilos = Executors.newFixedThreadPool(2)) {
                hilos.invokeAll(java.util.List.<Callable<Void>>of(
                        () -> { servicio.actualizar(a.id(), activo(false)); return null; },
                        () -> { servicio.actualizar(b.id(), activo(false)); return null; }));
            }
            assertThat(new JdbcTemplate(dataSource).queryForObject(
                    "SELECT count(*) FROM usuarios WHERE es_admin AND activo", Long.class)).isEqualTo(1);
        }
    }
}
