package com.careerradar.search;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JobSourceRepository {

    private static final String COLUMNS = """
            id, usuario_id, kind, target, location, active, created_at, last_run_at, last_status, last_message, last_found, last_created
            """;

    /**
     * Sources whose last run did not finish (or that never ran) go first, then the ones that ran longest ago. When an
     * API cuts a run short because of its limit, the searches left out are the first of the next run.
     */
    private static final String FAIR_ORDER = " ORDER BY (last_status IS NOT DISTINCT FROM 'OK'), last_run_at NULLS FIRST, id";

    private final JdbcClient jdbc;

    public JobSourceRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<JobSource> all(int userId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM job_sources WHERE usuario_id = :user"
                + " ORDER BY kind, target, location NULLS FIRST").param("user", userId)
                .query(JobSourceRepository::row).list();
    }

    /** For the automatic run: the sources of every active user, each with its owner. Not for web requests. */
    public List<JobSource> activeOfEveryUser() {
        return jdbc.sql("SELECT " + COLUMNS
                + " FROM job_sources WHERE active AND usuario_id IN (SELECT id FROM usuarios WHERE activo)" + FAIR_ORDER)
                .query(JobSourceRepository::row).list();
    }

    public List<JobSource> activeOf(int userId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM job_sources WHERE active AND usuario_id = :user" + FAIR_ORDER)
                .param("user", userId).query(JobSourceRepository::row).list();
    }

    public Optional<JobSource> find(int userId, int id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM job_sources WHERE id = :id AND usuario_id = :user")
                .param("id", id).param("user", userId)
                .query(JobSourceRepository::row).optional();
    }

    /** Empty when the same search / board already exists. */
    public Optional<JobSource> create(int userId, SourceKind kind, String target, String location) {
        try {
            int id = jdbc.sql("""
                    INSERT INTO job_sources (usuario_id, kind, target, location)
                    VALUES (:user, :kind, :target, :location) RETURNING id
                    """)
                    .param("user", userId).param("kind", kind.name()).param("target", target).param("location", location)
                    .query(Integer.class).single();
            return find(userId, id);
        } catch (DuplicateKeyException e) {
            return Optional.empty();
        }
    }

    public Optional<JobSource> setActive(int userId, int id, boolean active) {
        jdbc.sql("UPDATE job_sources SET active = :active WHERE id = :id AND usuario_id = :user")
                .param("active", active).param("id", id).param("user", userId).update();
        return find(userId, id);
    }

    public void recordRun(JobSource source, String status, String message, Integer found, Integer created) {
        jdbc.sql("""
                UPDATE job_sources SET last_run_at = NOW(), last_status = :status, last_message = :message,
                       last_found = :found, last_created = :created
                WHERE id = :id AND usuario_id = :user
                """).param("status", status).param("message", message).param("found", found)
                .param("created", created).param("id", source.id()).param("user", source.userId()).update();
    }

    /** When any of the user's search sources last ran (survives restarts, unlike the runner's in-memory status). */
    public Optional<LocalDateTime> lastRunAt(int userId) {
        return jdbc.sql("SELECT max(last_run_at) FROM job_sources WHERE usuario_id = :user").param("user", userId)
                .query(LocalDateTime.class).optional();
    }

    /** Offers of the user added since the given moment: [all, from the daily sheet]. */
    public int[] offersAddedSince(int userId, LocalDateTime since) {
        return jdbc.sql("""
                SELECT count(*), count(*) FILTER (WHERE importada_de_hoja)
                FROM ofertas WHERE usuario_id = :user AND fecha_deteccion >= :since
                """).param("user", userId).param("since", since)
                .query((rs, n) -> new int[] {rs.getInt(1), rs.getInt(2)}).single();
    }

    private static JobSource row(ResultSet rs, int n) throws SQLException {
        Timestamp run = rs.getTimestamp("last_run_at");
        return new JobSource(rs.getInt("id"), rs.getInt("usuario_id"), SourceKind.valueOf(rs.getString("kind")), rs.getString("target"),
                rs.getString("location"), rs.getBoolean("active"), rs.getTimestamp("created_at").toLocalDateTime(),
                run == null ? null : run.toLocalDateTime(), rs.getString("last_status"), rs.getString("last_message"),
                (Integer) rs.getObject("last_found"), (Integer) rs.getObject("last_created"));
    }
}
