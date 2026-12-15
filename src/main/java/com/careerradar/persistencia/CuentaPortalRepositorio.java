package com.careerradar.persistencia;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** cuentas_portales: alta, consulta y edición. Sin borrado (las ofertas pueden apuntar a ellas). */
@Repository
public class CuentaPortalRepositorio {

    private final JdbcClient jdbc;

    public CuentaPortalRepositorio(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private static CuentaPortal fila(ResultSet rs) throws SQLException {
        return new CuentaPortal(rs.getInt("id"), rs.getString("portal"), rs.getString("usuario_email"),
                rs.getString("metodo_acceso"), rs.getString("url_login"), rs.getString("referencia_gestor_claves"),
                rs.getString("notas"), Filas.fechaHora(rs, "actualizado_en"));
    }

    public List<CuentaPortal> listar() {
        return jdbc.sql("SELECT * FROM cuentas_portales ORDER BY lower(portal)").query((rs, n) -> fila(rs)).list();
    }

    public Optional<CuentaPortal> buscar(int id) {
        return jdbc.sql("SELECT * FROM cuentas_portales WHERE id = :id").param("id", id).query((rs, n) -> fila(rs)).optional();
    }

    public boolean existe(int id) {
        return jdbc.sql("SELECT count(*) FROM cuentas_portales WHERE id = :id").param("id", id).query(Long.class).single() > 0;
    }

    public CuentaPortal crear(String portal, String usuarioEmail, String metodo, String urlLogin, String referencia, String notas) {
        return jdbc.sql("""
                INSERT INTO cuentas_portales (portal, usuario_email, metodo_acceso, url_login, referencia_gestor_claves, notas)
                VALUES (:portal, :email, :metodo, :url, :ref, :notas)
                RETURNING *
                """)
                .param("portal", portal).param("email", usuarioEmail).param("metodo", metodo)
                .param("url", urlLogin).param("ref", referencia).param("notas", notas)
                .query((rs, n) -> fila(rs)).single();
    }

    public Optional<CuentaPortal> actualizar(int id, String portal, String usuarioEmail, String metodo, String urlLogin,
            String referencia, String notas) {
        return jdbc.sql("""
                UPDATE cuentas_portales SET portal = :portal, usuario_email = :email, metodo_acceso = :metodo,
                    url_login = :url, referencia_gestor_claves = :ref, notas = :notas, actualizado_en = NOW()
                WHERE id = :id
                RETURNING *
                """)
                .param("id", id).param("portal", portal).param("email", usuarioEmail).param("metodo", metodo)
                .param("url", urlLogin).param("ref", referencia).param("notas", notas)
                .query((rs, n) -> fila(rs)).optional();
    }
}
