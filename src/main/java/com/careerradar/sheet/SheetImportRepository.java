package com.careerradar.sheet;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.careerradar.dominio.EstadoOferta;

/** The copies of each user's imported sheets (insert-only table importaciones_hoja). */
@Repository
public class SheetImportRepository {

    private final JdbcClient jdbc;

    public SheetImportRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** One past import, without the file content. */
    public record ImportSummary(long id, String fileName, int rows, int newOffers, int duplicates, int discarded,
            int statesApplied, LocalDateTime importedAt) {
    }

    long save(int userId, String fileName, String content, int rows, int newOffers, int duplicates, int discarded, int states) {
        return jdbc.sql("""
                INSERT INTO importaciones_hoja (usuario_id, nombre_archivo, contenido, filas, nuevas, duplicadas, descartadas,
                                                estados_pasados)
                VALUES (:user, :name, :content, :rows, :newOffers, :duplicates, :discarded, :states)
                RETURNING id
                """)
                .param("user", userId)
                .param("name", fileName)
                .param("content", content)
                .param("rows", rows)
                .param("newOffers", newOffers)
                .param("duplicates", duplicates)
                .param("discarded", discarded)
                .param("states", states)
                .query(Long.class)
                .single();
    }

    public List<ImportSummary> list(int userId) {
        return jdbc.sql("""
                SELECT id, nombre_archivo, filas, nuevas, duplicadas, descartadas, estados_pasados, importado_en
                FROM importaciones_hoja WHERE usuario_id = :user ORDER BY importado_en DESC, id DESC LIMIT 50
                """)
                .param("user", userId)
                .query((rs, n) -> new ImportSummary(rs.getLong("id"), rs.getString("nombre_archivo"), rs.getInt("filas"),
                        rs.getInt("nuevas"), rs.getInt("duplicadas"), rs.getInt("descartadas"),
                        rs.getInt("estados_pasados"), rs.getTimestamp("importado_en").toLocalDateTime()))
                .list();
    }

    EstadoOferta state(int userId, long offerId) {
        return EstadoOferta.valueOf(jdbc.sql("SELECT estado FROM ofertas WHERE id = :id AND usuario_id = :user")
                .param("id", offerId).param("user", userId).query(String.class).single());
    }
}
