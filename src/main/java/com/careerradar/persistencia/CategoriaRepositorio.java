package com.careerradar.persistencia;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.careerradar.analisis.CategoriasActivas;
import com.careerradar.dominio.Perfil;

/**
 * Names and CVs from categorias_config (common) and the on/off switch of each user from categorias_usuario.
 * Es también la fuente de "qué categorías se procesan" del analizador.
 */
@Repository
public class CategoriaRepositorio implements CategoriasActivas {

    private final JdbcClient jdbc;

    public CategoriaRepositorio(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Set<Perfil> activas(int usuarioId) {
        Set<Perfil> activas = EnumSet.noneOf(Perfil.class);
        jdbc.sql("SELECT codigo FROM categorias_usuario WHERE usuario_id = :usuario AND activa")
                .param("usuario", usuarioId).query(String.class).list()
                .forEach(c -> activas.add(Perfil.valueOf(c)));
        return activas;
    }

    private static Categoria fila(ResultSet rs) throws SQLException {
        return new Categoria(rs.getString("codigo"), rs.getString("nombre_visible"), rs.getBoolean("activa"),
                rs.getString("cv_es_default"), rs.getString("cv_en_default"), Filas.fechaHora(rs, "actualizado_en"));
    }

    private static final String SELECT = """
            SELECT c.codigo, c.nombre_visible, u.activa, c.cv_es_default, c.cv_en_default, u.actualizado_en
            FROM categorias_config c JOIN categorias_usuario u ON u.codigo = c.codigo
            WHERE u.usuario_id = :usuario
            """;

    public List<Categoria> listar(int usuarioId) {
        return jdbc.sql(SELECT + " ORDER BY c.codigo").param("usuario", usuarioId).query((rs, n) -> fila(rs)).list();
    }

    public Optional<Categoria> cambiarActiva(int usuarioId, Perfil codigo, boolean activa) {
        jdbc.sql("""
                UPDATE categorias_usuario SET activa = :activa, actualizado_en = NOW()
                WHERE usuario_id = :usuario AND codigo = :codigo
                """)
                .param("usuario", usuarioId).param("activa", activa).param("codigo", codigo.name()).update();
        return jdbc.sql(SELECT + " AND c.codigo = :codigo").param("usuario", usuarioId).param("codigo", codigo.name())
                .query((rs, n) -> fila(rs)).optional();
    }
}
