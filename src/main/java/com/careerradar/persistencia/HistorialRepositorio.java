package com.careerradar.persistencia;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.careerradar.dominio.EstadoOferta;

/**
 * historial_estados: solo INSERT y SELECT (la base de datos rechaza UPDATE y DELETE).
 * It has no usuario_id: each row belongs to the owner of its offer.
 */
@Repository
public class HistorialRepositorio {

    private final JdbcClient jdbc;

    public HistorialRepositorio(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void registrar(int usuarioId, long ofertaId, EstadoOferta anterior, EstadoOferta nuevo, String comentario) {
        int filas = jdbc.sql("""
                INSERT INTO historial_estados (oferta_id, estado_anterior, estado_nuevo, comentario)
                SELECT id, :anterior, :nuevo, :comentario FROM ofertas WHERE id = :oferta AND usuario_id = :usuario
                """)
                .param("usuario", usuarioId)
                .param("oferta", ofertaId)
                .param("anterior", anterior == null ? null : anterior.name())
                .param("nuevo", nuevo.name())
                .param("comentario", comentario)
                .update();
        if (filas != 1) {
            throw new IllegalStateException("History not written for offer " + ofertaId);
        }
    }

    public List<HistorialEstado> deOferta(int usuarioId, long ofertaId) {
        return jdbc.sql("""
                SELECT h.id, h.estado_anterior, h.estado_nuevo, h.cambiado_en, h.comentario
                FROM historial_estados h JOIN ofertas o ON o.id = h.oferta_id
                WHERE h.oferta_id = :oferta AND o.usuario_id = :usuario ORDER BY h.cambiado_en, h.id
                """)
                .param("usuario", usuarioId)
                .param("oferta", ofertaId)
                .query((rs, n) -> new HistorialEstado(rs.getLong("id"), rs.getString("estado_anterior"),
                        rs.getString("estado_nuevo"), Filas.fechaHora(rs, "cambiado_en"), rs.getString("comentario")))
                .list();
    }
}
