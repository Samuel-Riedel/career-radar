package com.careerradar.search;

import java.time.LocalDateTime;

/** One row of job_sources: a keyword search or a company board, plus how its last run went. */
public record JobSource(
        int id,
        SourceKind kind,
        String target,
        String location,
        boolean active,
        LocalDateTime createdAt,
        LocalDateTime lastRunAt,
        String lastStatus,
        String lastMessage,
        Integer lastFound,
        Integer lastCreated) {
}
