package com.careerradar.api;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

import com.careerradar.search.SearchRunner;

/** Without API keys, Adzuna, Jooble and InfoJobs are skipped (NO_KEY) and nothing is requested. */
@TestPropertySource(properties = {
        "career-radar.search.adzuna.base-url=http://127.0.0.1:9",
        "career-radar.search.jooble.base-url=http://127.0.0.1:9",
        "career-radar.search.adzuna.app-id=", "career-radar.search.adzuna.app-key=",
        "career-radar.search.jooble.api-key=",
        "career-radar.search.infojobs.base-url=http://127.0.0.1:9",
        "career-radar.search.infojobs.client-id=", "career-radar.search.infojobs.client-secret="})
class SearchWithoutKeysTest extends PruebaApi {

    @Autowired
    SearchRunner runner;

    @Test
    void sourcesWithoutKeyAreSkipped() {
        jdbc.update("UPDATE job_sources SET active = (kind IN ('ADZUNA', 'JOOBLE', 'INFOJOBS'))");
        SearchRunner.Summary s = runner.runAll();
        assertThat(s.sources()).isEqualTo(36);
        assertThat(s.found()).isZero();
        assertThat(s.failedSources()).isZero();
        assertThat(jdbc.queryForList("SELECT DISTINCT last_status FROM job_sources WHERE active", String.class)).containsExactly("NO_KEY");
        assertThat(runner.status(1).keysConfigured()).containsEntry(com.careerradar.search.SourceKind.ADZUNA, false)
                .containsEntry(com.careerradar.search.SourceKind.INFOJOBS, false);
    }
}
