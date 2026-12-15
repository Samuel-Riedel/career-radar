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

/** categorias_config. Es también la fuente de "qué categorías se procesan" del analizador. */
@Repository
public class CategoriaRepositorio implements CategoriasActivas {

    private final JdbcClient jdbc;

    public CategoriaRepositorio(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Set<Perfil> activas() {
        Set<Perfil> activas = EnumSet.noneOf(Perfil.class);
        jdbc.sql("SELECT codigo FROM categorias_config WHERE activa").query(String.class).list()
                .forEach(c -> activas.add(Perfil.valueOf(c)));
        return activas;
    }

    private static Categoria fila(ResultSet rs) throws SQLException {
        return new Categoria(rs.getString("codigo"), rs.getString("nombre_visible"), rs.getBoolean("activa"),
                rs.getString("cv_es_default"), rs.getString("cv_en_default"), Filas.fechaHora(rs, "actualizado_en"));
    }

    public List<Categoria> listar() {
        return jdbc.sql("SELECT * FROM categorias_config ORDER BY codigo").query((rs, n) -> fila(rs)).list();
    }

    public Optional<Categoria> cambiarActiva(Perfil codigo, boolean activa) {
        return jdbc.sql("""
                UPDATE categorias_config SET activa = :activa, actualizado_en = NOW()
                WHERE codigo = :codigo RETURNING *
                """)
                .param("activa", activa).param("codigo", codigo.name())
                .query((rs, n) -> fila(rs)).optional();
    }
}
