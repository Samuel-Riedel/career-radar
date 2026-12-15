package com.careerradar.persistencia;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.careerradar.analisis.ListaNegraDominios;

/**
 * dominios_bloqueados. Es también la lista negra que usa el filtro: se lee en cada
 * análisis, así que un cambio desde la API se aplica a la siguiente oferta.
 */
@Repository
public class DominioBloqueadoRepositorio implements ListaNegraDominios {

    private final JdbcClient jdbc;

    public DominioBloqueadoRepositorio(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<String> dominiosActivos() {
        return jdbc.sql("SELECT dominio FROM dominios_bloqueados WHERE activo ORDER BY dominio").query(String.class).list();
    }

    private static DominioBloqueado fila(ResultSet rs) throws SQLException {
        return new DominioBloqueado(rs.getInt("id"), rs.getString("dominio"), rs.getString("motivo"),
                rs.getBoolean("activo"), Filas.fechaHora(rs, "creado_en"), Filas.fechaHora(rs, "actualizado_en"));
    }

    public List<DominioBloqueado> listar() {
        return jdbc.sql("SELECT * FROM dominios_bloqueados ORDER BY dominio").query((rs, n) -> fila(rs)).list();
    }

    public DominioBloqueado crear(String dominio, String motivo) {
        return jdbc.sql("INSERT INTO dominios_bloqueados (dominio, motivo) VALUES (:d, :m) RETURNING *")
                .param("d", dominio).param("m", motivo)
                .query((rs, n) -> fila(rs)).single();
    }

    /** Cambia activo y/o motivo (los null se dejan como están). */
    public Optional<DominioBloqueado> actualizar(int id, Boolean activo, String motivo) {
        return jdbc.sql("""
                UPDATE dominios_bloqueados SET activo = COALESCE(:activo, activo), motivo = COALESCE(:motivo, motivo),
                    actualizado_en = NOW()
                WHERE id = :id RETURNING *
                """)
                .param("id", id).param("activo", activo).param("motivo", motivo)
                .query((rs, n) -> fila(rs)).optional();
    }
}
