package com.careerradar.search;

import java.time.LocalDateTime;

import com.fasterxml.jackson.annotation.JsonIgnore;

/** One row of job_sources: a keyword search or a company board, plus how its last run went. It belongs to one user. */
public record JobSource(
        int id,
        @JsonIgnore int userId,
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
