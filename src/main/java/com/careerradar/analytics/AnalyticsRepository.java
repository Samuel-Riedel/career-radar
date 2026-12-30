package com.careerradar.analytics;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.careerradar.analisis.PerfilCandidato;
import com.careerradar.analisis.PerfilesCandidato;

/** Read-only queries behind the dashboard analytics: only the offers of the given user. */
@Repository
public class AnalyticsRepository {

    private final JdbcClient jdbc;
    private final PerfilesCandidato perfiles;

    public AnalyticsRepository(JdbcClient jdbc, PerfilesCandidato perfiles) {
        this.jdbc = jdbc;
        this.perfiles = perfiles;
    }

    /**
     * Highest stage each offer reached, looking at its current state and its whole history:
     * 0 not applied, 1 applied, 2 technical test or interview, 3 offer, 4 hired.
     */
    private static final String STAGES = """
            WITH stages AS (
                SELECT o.id, lower(btrim(o.empresa)) AS company_key, min(o.empresa) AS company,
                       o.perfil_asignado AS profile,
                       max(CASE x.s WHEN 'APLICADA' THEN 1 WHEN 'PRUEBA_TECNICA' THEN 2 WHEN 'ENTREVISTA' THEN 2
                                    WHEN 'OFERTA' THEN 3 WHEN 'CONTRATADO' THEN 4 ELSE 0 END) AS stage
                FROM ofertas o
                JOIN LATERAL (SELECT o.estado AS s
                              UNION ALL
                              SELECT h.estado_nuevo FROM historial_estados h WHERE h.oferta_id = o.id) x ON TRUE
                WHERE o.usuario_id = :usuario
                GROUP BY o.id, o.empresa, o.perfil_asignado
            )
            """;

    public Analytics compute(int usuarioId) {
        long total = jdbc.sql("SELECT count(*) FROM ofertas WHERE usuario_id = :usuario").param("usuario", usuarioId)
                .query(Long.class).single();
        return new Analytics(
                total,
                counts(usuarioId, "SELECT estado, count(*) FROM ofertas WHERE usuario_id = :usuario "
                        + "GROUP BY estado ORDER BY count(*) DESC, estado"),
                salaries(usuarioId),
                counts(usuarioId, "SELECT tipo_contrato, count(*) FROM ofertas WHERE usuario_id = :usuario "
                        + "GROUP BY tipo_contrato ORDER BY count(*) DESC, tipo_contrato"),
                counts(usuarioId, "SELECT tipo_jornada, count(*) FROM ofertas WHERE usuario_id = :usuario "
                        + "GROUP BY tipo_jornada ORDER BY count(*) DESC, tipo_jornada"),
                counts(usuarioId, """
                        SELECT band, count(*) FROM (
                            SELECT CASE WHEN horas_semanales IS NULL THEN 'NOT_SPECIFIED'
                                        WHEN horas_semanales < 30 THEN 'UNDER_30'
                                        WHEN horas_semanales < 37.5 THEN 'FROM_30_TO_37'
                                        WHEN horas_semanales <= 40 THEN 'FROM_37_5_TO_40'
                                        ELSE 'OVER_40' END AS band,
                                   CASE WHEN horas_semanales IS NULL THEN 5 WHEN horas_semanales < 30 THEN 1
                                        WHEN horas_semanales < 37.5 THEN 2 WHEN horas_semanales <= 40 THEN 3 ELSE 4 END AS ord
                            FROM ofertas WHERE usuario_id = :usuario) t
                        GROUP BY band, ord ORDER BY ord
                        """),
                counts(usuarioId, """
                        SELECT nivel, count(*) FROM ofertas WHERE usuario_id = :usuario GROUP BY nivel
                        ORDER BY array_position(ARRAY['JUNIOR','ENTRY_LEVEL','MID','SENIOR','NO_ESPECIFICADO'], nivel::text)
                        """),
                counts(usuarioId, """
                        SELECT probabilidad_llamada, count(*) FROM ofertas WHERE usuario_id = :usuario GROUP BY probabilidad_llamada
                        ORDER BY array_position(ARRAY['ALTA','MEDIA','BAJA'], probabilidad_llamada::text)
                        """),
                technologies(usuarioId),
                funnel(usuarioId, total),
                rates(usuarioId, "company_key", "min(company)", 20),
                rates(usuarioId, "profile", "profile", 10));
    }

    private List<Analytics.Count> counts(int usuarioId, String sql) {
        return jdbc.sql(sql).param("usuario", usuarioId).query((rs, n) -> new Analytics.Count(rs.getString(1), rs.getLong(2))).list();
    }

    private Analytics.Salaries salaries(int usuarioId) {
        record Totals(long published, long hidden, BigDecimal avgMin, BigDecimal avgMax, BigDecimal lowest,
                BigDecimal highest, long monthly) {
        }
        Totals t = jdbc.sql("""
                SELECT count(*) FILTER (WHERE salario_explicito), count(*) FILTER (WHERE NOT salario_explicito),
                       round(avg(salario_min) FILTER (WHERE salario_explicito), 0),
                       round(avg(salario_max) FILTER (WHERE salario_explicito), 0),
                       min(salario_min) FILTER (WHERE salario_explicito), max(salario_max) FILTER (WHERE salario_explicito),
                       count(*) FILTER (WHERE salario_periodo_origen = 'MENSUAL')
                FROM ofertas WHERE usuario_id = :usuario
                """).param("usuario", usuarioId).query((rs, n) -> new Totals(rs.getLong(1), rs.getLong(2), rs.getBigDecimal(3), rs.getBigDecimal(4),
                rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getLong(7))).single();

        List<Analytics.Count> ranges = counts(usuarioId, """
                SELECT band, count(*) FROM (
                    SELECT CASE WHEN m < 18000 THEN 'UNDER_18K' WHEN m < 21000 THEN 'FROM_18K_TO_21K'
                                WHEN m < 24000 THEN 'FROM_21K_TO_24K' WHEN m < 28000 THEN 'FROM_24K_TO_28K'
                                WHEN m < 35000 THEN 'FROM_28K_TO_35K' ELSE 'FROM_35K' END AS band,
                           CASE WHEN m < 18000 THEN 1 WHEN m < 21000 THEN 2 WHEN m < 24000 THEN 3
                                WHEN m < 28000 THEN 4 WHEN m < 35000 THEN 5 ELSE 6 END AS ord
                    FROM (SELECT (salario_min + salario_max) / 2 AS m FROM ofertas WHERE usuario_id = :usuario AND salario_explicito) s) b
                GROUP BY band, ord ORDER BY ord
                """);
        List<Analytics.ProfileSalary> byProfile = jdbc.sql("""
                SELECT perfil_asignado, count(*), count(*) FILTER (WHERE salario_explicito),
                       round(avg(salario_min) FILTER (WHERE salario_explicito), 0),
                       round(avg(salario_max) FILTER (WHERE salario_explicito), 0)
                FROM ofertas WHERE usuario_id = :usuario GROUP BY perfil_asignado ORDER BY perfil_asignado
                """).param("usuario", usuarioId).query((rs, n) -> new Analytics.ProfileSalary(rs.getString(1), rs.getLong(2), rs.getLong(3),
                rs.getBigDecimal(4), rs.getBigDecimal(5))).list();
        return new Analytics.Salaries(t.published(), t.hidden(), t.avgMin(), t.avgMax(), t.lowest(), t.highest(),
                ranges, byProfile, t.monthly());
    }

    private List<Analytics.Technology> technologies(int usuarioId) {
        PerfilCandidato perfil = perfiles.de(usuarioId);
        return jdbc.sql("""
                SELECT tech, count(*) FROM ofertas, unnest(tecnologias) AS tech
                WHERE usuario_id = :usuario
                GROUP BY tech ORDER BY count(*) DESC, tech LIMIT 15
                """).param("usuario", usuarioId).query((rs, n) -> new Analytics.Technology(rs.getString(1), rs.getLong(2),
                perfil.tiene(rs.getString(1)))).list();
    }

    private List<Analytics.Count> funnel(int usuarioId, long total) {
        return jdbc.sql(STAGES + """
                SELECT count(*) FILTER (WHERE stage >= 1), count(*) FILTER (WHERE stage >= 2),
                       count(*) FILTER (WHERE stage >= 3), count(*) FILTER (WHERE stage >= 4)
                FROM stages
                """).param("usuario", usuarioId).query((rs, n) -> List.of(
                new Analytics.Count("DETECTED", total),
                new Analytics.Count("APPLIED", rs.getLong(1)),
                new Analytics.Count("TEST_OR_INTERVIEW", rs.getLong(2)),
                new Analytics.Count("OFFER", rs.getLong(3)),
                new Analytics.Count("HIRED", rs.getLong(4)))).single();
    }

    /** Only offers that were applied to count here. */
    private List<Analytics.Rate> rates(int usuarioId, String groupBy, String label, int limit) {
        return jdbc.sql(STAGES + """
                SELECT %s AS key,
                       count(*) AS applied,
                       count(*) FILTER (WHERE stage >= 2) AS advanced,
                       count(*) FILTER (WHERE stage >= 3) AS offers,
                       count(*) FILTER (WHERE stage >= 4) AS hired
                FROM stages WHERE stage >= 1
                GROUP BY %s
                ORDER BY applied DESC, key
                LIMIT %d
                """.formatted(label, groupBy, limit))
                .param("usuario", usuarioId)
                .query((rs, n) -> {
                    long applied = rs.getLong("applied");
                    long advanced = rs.getLong("advanced");
                    long hired = rs.getLong("hired");
                    return new Analytics.Rate(rs.getString("key"), applied, advanced, rs.getLong("offers"), hired,
                            percent(advanced, applied), percent(hired, applied));
                }).list();
    }

    private static BigDecimal percent(long part, long total) {
        return total == 0 ? BigDecimal.ZERO
                : BigDecimal.valueOf(part * 100L).divide(BigDecimal.valueOf(total), 1, RoundingMode.HALF_UP);
    }
}
