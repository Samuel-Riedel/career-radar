package com.careerradar.search;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Automatic runs, only when career-radar.search.enabled=true (off by default and in tests).
 * Default: three times a day, so every API sees a handful of requests per day.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "career-radar.search.enabled", havingValue = "true")
class SearchScheduler {

    private final SearchRunner runner;

    SearchScheduler(SearchRunner runner) {
        this.runner = runner;
    }

    @Scheduled(cron = "${career-radar.search.cron:0 0 8,14,20 * * *}", zone = "Europe/Madrid")
    void scheduledRun() {
        runner.runAll();
    }
}
