package com.careerradar.persistencia;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.careerradar.dominio.EstadoOferta;

/** historial_estados: solo INSERT y SELECT (la base de datos rechaza UPDATE y DELETE). */
@Repository
public class HistorialRepositorio {

    private final JdbcClient jdbc;

    public HistorialRepositorio(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void registrar(long ofertaId, EstadoOferta anterior, EstadoOferta nuevo, String comentario) {
        jdbc.sql("""
                INSERT INTO historial_estados (oferta_id, estado_anterior, estado_nuevo, comentario)
                VALUES (:oferta, :anterior, :nuevo, :comentario)
                """)
                .param("oferta", ofertaId)
                .param("anterior", anterior == null ? null : anterior.name())
                .param("nuevo", nuevo.name())
                .param("comentario", comentario)
                .update();
    }

    public List<HistorialEstado> deOferta(long ofertaId) {
        return jdbc.sql("""
                SELECT id, estado_anterior, estado_nuevo, cambiado_en, comentario
                FROM historial_estados WHERE oferta_id = :oferta ORDER BY cambiado_en, id
                """)
                .param("oferta", ofertaId)
                .query((rs, n) -> new HistorialEstado(rs.getLong("id"), rs.getString("estado_anterior"),
                        rs.getString("estado_nuevo"), Filas.fechaHora(rs, "cambiado_en"), rs.getString("comentario")))
                .list();
    }
}
