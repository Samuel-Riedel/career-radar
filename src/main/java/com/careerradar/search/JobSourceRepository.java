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
            id, kind, target, location, active, created_at, last_run_at, last_status, last_message, last_found, last_created
            """;

    private final JdbcClient jdbc;

    public JobSourceRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<JobSource> all() {
        return jdbc.sql("SELECT " + COLUMNS + " FROM job_sources ORDER BY kind, target, location NULLS FIRST")
                .query(JobSourceRepository::row).list();
    }

    public List<JobSource> active() {
        return jdbc.sql("SELECT " + COLUMNS + " FROM job_sources WHERE active ORDER BY id")
                .query(JobSourceRepository::row).list();
    }

    public Optional<JobSource> find(int id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM job_sources WHERE id = :id").param("id", id)
                .query(JobSourceRepository::row).optional();
    }

    /** Empty when the same search / board already exists. */
    public Optional<JobSource> create(SourceKind kind, String target, String location) {
        try {
            int id = jdbc.sql("INSERT INTO job_sources (kind, target, location) VALUES (:kind, :target, :location) RETURNING id")
                    .param("kind", kind.name()).param("target", target).param("location", location)
                    .query(Integer.class).single();
            return find(id);
        } catch (DuplicateKeyException e) {
            return Optional.empty();
        }
    }

    public Optional<JobSource> setActive(int id, boolean active) {
        jdbc.sql("UPDATE job_sources SET active = :active WHERE id = :id").param("active", active).param("id", id).update();
        return find(id);
    }

    public void recordRun(int id, String status, String message, Integer found, Integer created) {
        jdbc.sql("""
                UPDATE job_sources SET last_run_at = NOW(), last_status = :status, last_message = :message,
                       last_found = :found, last_created = :created
                WHERE id = :id
                """).param("status", status).param("message", message).param("found", found)
                .param("created", created).param("id", id).update();
    }

    /** When any search source last ran (survives restarts, unlike the runner's in-memory status). */
    public Optional<LocalDateTime> lastRunAt() {
        return jdbc.sql("SELECT max(last_run_at) FROM job_sources").query(LocalDateTime.class).optional();
    }

    /** Offers added since the given moment: [all, from the daily sheet]. */
    public int[] offersAddedSince(LocalDateTime since) {
        return jdbc.sql("""
                SELECT count(*), count(*) FILTER (WHERE importada_de_hoja)
                FROM ofertas WHERE fecha_deteccion >= :since
                """).param("since", since)
                .query((rs, n) -> new int[] {rs.getInt(1), rs.getInt(2)}).single();
    }

    private static JobSource row(ResultSet rs, int n) throws SQLException {
        Timestamp run = rs.getTimestamp("last_run_at");
        return new JobSource(rs.getInt("id"), SourceKind.valueOf(rs.getString("kind")), rs.getString("target"),
                rs.getString("location"), rs.getBoolean("active"), rs.getTimestamp("created_at").toLocalDateTime(),
                run == null ? null : run.toLocalDateTime(), rs.getString("last_status"), rs.getString("last_message"),
                (Integer) rs.getObject("last_found"), (Integer) rs.getObject("last_created"));
    }
}
