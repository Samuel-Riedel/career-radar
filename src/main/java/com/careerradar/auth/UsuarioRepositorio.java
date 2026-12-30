package com.careerradar.auth;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** usuarios: create, read and update. There is no delete: a user is deactivated. */
@Repository
public class UsuarioRepositorio {

    /** Every column except the two hashes. */
    private static final String COLUMNAS =
            "id, nombre_usuario, nombre_visible, es_admin, activo, creado_en, ultimo_acceso, token_creado_en";

    private final JdbcClient jdbc;

    public UsuarioRepositorio(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private static Usuario fila(ResultSet rs) throws SQLException {
        return new Usuario(rs.getInt("id"), rs.getString("nombre_usuario"), rs.getString("nombre_visible"),
                rs.getBoolean("es_admin"), rs.getBoolean("activo"), fechaHora(rs, "creado_en"),
                fechaHora(rs, "ultimo_acceso"), fechaHora(rs, "token_creado_en"));
    }

    private static LocalDateTime fechaHora(ResultSet rs, String col) throws SQLException {
        Timestamp t = rs.getTimestamp(col);
        return t == null ? null : t.toLocalDateTime();
    }

    /** Also returns deactivated users: whoever signs users in must check {@link Usuario#activo()}. */
    public Optional<Usuario> buscarPorNombreUsuario(String nombreUsuario) {
        return jdbc.sql("SELECT " + COLUMNAS + " FROM usuarios WHERE nombre_usuario = :nombre")
                .param("nombre", nombreUsuario).query((rs, n) -> fila(rs)).optional();
    }

    public Optional<Usuario> buscarPorId(int id) {
        return jdbc.sql("SELECT " + COLUMNAS + " FROM usuarios WHERE id = :id").param("id", id)
                .query((rs, n) -> fila(rs)).optional();
    }

    /** The user of an open session, only while active and with the same password as when they signed in. */
    Optional<Usuario> buscarPorSesion(SesionUsuario sesion) {
        return jdbc.sql("SELECT " + COLUMNAS + """
                 FROM usuarios WHERE id = :id AND activo
                  AND encode(sha256(convert_to(hash_contrasena, 'UTF8')), 'hex') = :huella
                """)
                .param("id", sesion.usuarioId()).param("huella", sesion.huellaContrasena())
                .query((rs, n) -> fila(rs)).optional();
    }

    public Optional<Usuario> buscarActivoPorHashToken(String sha256Hex) {
        return jdbc.sql("SELECT " + COLUMNAS + " FROM usuarios WHERE hash_token_api = :hash AND activo")
                .param("hash", sha256Hex).query((rs, n) -> fila(rs)).optional();
    }

    /** BCrypt hash, only to check a password. Never put it in a response or a log. */
    public Optional<String> hashContrasena(int id) {
        return jdbc.sql("SELECT hash_contrasena FROM usuarios WHERE id = :id").param("id", id)
                .query(String.class).optional();
    }

    public List<Usuario> listarTodos() {
        return jdbc.sql("SELECT " + COLUMNAS + " FROM usuarios ORDER BY id").query((rs, n) -> fila(rs)).list();
    }

    public Usuario crear(String nombreUsuario, String nombreVisible, String hashContrasena, boolean esAdmin) {
        return jdbc.sql("""
                INSERT INTO usuarios (nombre_usuario, nombre_visible, hash_contrasena, es_admin)
                VALUES (:nombre, :visible, :hash, :admin)
                RETURNING\s""" + COLUMNAS)
                .param("nombre", nombreUsuario).param("visible", nombreVisible)
                .param("hash", hashContrasena).param("admin", esAdmin)
                .query((rs, n) -> fila(rs)).single();
    }

    /** Raw updates. Use {@link UsuarioServicio#actualizar}, which protects the last active admin. */
    boolean cambiarEstadoActivo(int id, boolean activo) {
        return jdbc.sql("UPDATE usuarios SET activo = :activo WHERE id = :id")
                .param("activo", activo).param("id", id).update() > 0;
    }

    boolean cambiarEsAdmin(int id, boolean esAdmin) {
        return jdbc.sql("UPDATE usuarios SET es_admin = :admin WHERE id = :id")
                .param("admin", esAdmin).param("id", id).update() > 0;
    }

    boolean cambiarNombreVisible(int id, String nombreVisible) {
        return jdbc.sql("UPDATE usuarios SET nombre_visible = :visible WHERE id = :id")
                .param("visible", nombreVisible).param("id", id).update() > 0;
    }

    public boolean cambiarContrasena(int id, String nuevoHash) {
        return jdbc.sql("UPDATE usuarios SET hash_contrasena = :hash WHERE id = :id")
                .param("hash", nuevoHash).param("id", id).update() > 0;
    }

    /** Saves (or rotates) the token: the previous one stops working at once. */
    public boolean guardarHashToken(int id, String sha256Hex) {
        return jdbc.sql("UPDATE usuarios SET hash_token_api = :hash, token_creado_en = NOW() WHERE id = :id")
                .param("hash", sha256Hex).param("id", id).update() > 0;
    }

    public boolean revocarToken(int id) {
        return jdbc.sql("UPDATE usuarios SET hash_token_api = NULL, token_creado_en = NULL WHERE id = :id")
                .param("id", id).update() > 0;
    }

    /** At most one write per minute: with an API token this runs on every request. */
    public void registrarAcceso(int id) {
        jdbc.sql("""
                UPDATE usuarios SET ultimo_acceso = NOW()
                WHERE id = :id AND (ultimo_acceso IS NULL OR ultimo_acceso < NOW() - INTERVAL '1 minute')
                """).param("id", id).update();
    }

    /**
     * Inside a transaction it also locks those rows, so two admins deactivating each other
     * at the same time cannot leave the application without any admin.
     */
    public long contarAdminsActivos() {
        return jdbc.sql("""
                SELECT count(*) FROM (
                    SELECT id FROM usuarios WHERE es_admin AND activo ORDER BY id FOR UPDATE
                ) admins
                """).query(Long.class).single();
    }
}
