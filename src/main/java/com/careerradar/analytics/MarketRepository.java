package com.careerradar.analytics;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.careerradar.analisis.PerfilCandidato;
import com.careerradar.analisis.PerfilesCandidato;
import com.careerradar.analytics.Analytics.Count;
import com.careerradar.analytics.Analytics.Technology;
import com.careerradar.dominio.JobGroup;
import com.careerradar.dominio.Perfil;
import com.careerradar.persistencia.OfertaRepositorio;

/** Read-only counts behind the "Mercado" tab: only the offers of the given user. */
@Repository
public class MarketRepository {

    private static final int TOP_TECHNOLOGIES = 15;
    private static final int TOP_PORTALS = 10;
    private static final int WEEKS = 12;

    private final JdbcClient jdbc;
    private final PerfilesCandidato perfiles;

    public MarketRepository(JdbcClient jdbc, PerfilesCandidato perfiles) {
        this.jdbc = jdbc;
        this.perfiles = perfiles;
    }

    /** The user's offers in the chosen period and category: everything but the start date and the weekly table is counted on these. */
    private record Scope(String where, Map<String, Object> params) {

        static Scope of(int usuarioId, Market.Period period, Perfil category) {
            String where = " WHERE o.usuario_id = :usuario";
            Map<String, Object> params = new HashMap<>(Map.of("usuario", usuarioId));
            if (period.interval != null) {
                where += " AND o.fecha_deteccion >= NOW() - " + period.interval;
            }
            if (category != null) {
                where += " AND o.perfil_asignado = :category";
                params.put("category", category.name());
            }
            return new Scope(where, params);
        }
    }

    public Market compute(int usuarioId, Market.Period period, Perfil category) {
        record Totals(long offers, long junior, long remoteSpain, long withSalary, long noTechnology) {
        }
        Scope scope = Scope.of(usuarioId, period, category);
        Totals totals = jdbc.sql("""
                SELECT count(*), count(*) FILTER (WHERE o.nivel IN ('JUNIOR', 'ENTRY_LEVEL')),
                       count(*) FILTER (WHERE o.modalidad = 'REMOTO_ESPANA'), count(*) FILTER (WHERE o.salario_explicito),
                       count(*) FILTER (WHERE coalesce(cardinality(o.tecnologias), 0) = 0)
                FROM ofertas o""" + scope.where()).params(scope.params())
                .query((rs, n) -> new Totals(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5))).single();
        return new Market(
                since(usuarioId), totals.offers(), totals.junior(), totals.remoteSpain(), totals.withSalary(),
                countBy("perfil_asignado", scope),
                jobGroups(scope), otherJobs(scope),
                technologies(usuarioId, scope), totals.noTechnology(),
                countBy("modalidad", scope), countBy("nivel", scope), countBy("tipo_contrato", scope),
                countBy("idioma", scope), countBy("portal_origen", scope).stream().limit(TOP_PORTALS).toList(),
                weeks(usuarioId));
    }

    private LocalDateTime since(int usuarioId) {
        return jdbc.sql("SELECT min(fecha_deteccion) FROM ofertas WHERE usuario_id = :usuario").param("usuario", usuarioId)
                .query((rs, n) -> {
                    Timestamp first = rs.getTimestamp(1);
                    return new LocalDateTime[] {first == null ? null : first.toLocalDateTime()};
                }).single()[0];
    }

    /** @param column a fixed column name, never something that comes from the request */
    private List<Count> countBy(String column, Scope scope) {
        return jdbc.sql("SELECT o.%1$s, count(*) FROM ofertas o%2$s GROUP BY o.%1$s ORDER BY count(*) DESC, o.%1$s"
                .formatted(column, scope.where())).params(scope.params()).query(MarketRepository::count).list();
    }

    private List<Count> jobGroups(Scope scope) {
        Map<String, Object> params = new HashMap<>(scope.params());
        List<String> rows = new ArrayList<>();
        for (JobGroup group : JobGroup.values()) {
            rows.add("('" + group.name() + "', :" + group.name() + ")");
            params.put(group.name(), group.titlePattern);
        }
        return jdbc.sql("SELECT g.code, count(*) FROM ofertas o JOIN (VALUES " + String.join(", ", rows) + ") AS g(code, pattern) ON "
                + OfertaRepositorio.TITLE_WORDS + " ~ g.pattern" + scope.where() + " GROUP BY g.code ORDER BY count(*) DESC, g.code")
                .params(params).query(MarketRepository::count).list();
    }

    private long otherJobs(Scope scope) {
        return jdbc.sql("SELECT count(*) FROM ofertas o" + scope.where() + " AND NOT " + OfertaRepositorio.TITLE_WORDS + " ~ :anyGroup")
                .params(scope.params())
                .param("anyGroup", Arrays.stream(JobGroup.values()).map(g -> g.titlePattern).collect(Collectors.joining("|")))
                .query(Long.class).single();
    }

    private List<Technology> technologies(int usuarioId, Scope scope) {
        PerfilCandidato perfil = perfiles.de(usuarioId);
        return jdbc.sql("SELECT tech, count(*) FROM ofertas o CROSS JOIN unnest(o.tecnologias) AS tech" + scope.where()
                + " GROUP BY tech ORDER BY count(*) DESC, tech LIMIT " + TOP_TECHNOLOGIES).params(scope.params())
                .query((rs, n) -> new Technology(rs.getString(1), rs.getLong(2), perfil.tiene(rs.getString(1)))).list();
    }

    private List<Market.Week> weeks(int usuarioId) {
        Map<LocalDate, List<Count>> byWeek = new LinkedHashMap<>();
        jdbc.sql("""
                SELECT date_trunc('week', fecha_deteccion)::date AS monday, perfil_asignado, count(*)
                FROM ofertas
                WHERE usuario_id = :usuario
                  AND fecha_deteccion >= date_trunc('week', NOW()::timestamp) - make_interval(weeks => %d)
                GROUP BY monday, perfil_asignado ORDER BY monday DESC, perfil_asignado
                """.formatted(WEEKS - 1)).param("usuario", usuarioId)
                .query(rs -> {
                    byWeek.computeIfAbsent(rs.getObject(1, LocalDate.class), monday -> new ArrayList<>())
                            .add(new Count(rs.getString(2), rs.getLong(3)));
                });
        return byWeek.entrySet().stream()
                .map(e -> new Market.Week(e.getKey(), e.getValue().stream().mapToLong(Count::n).sum(), e.getValue())).toList();
    }

    private static Count count(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new Count(rs.getString(1), rs.getLong(2));
    }
}
