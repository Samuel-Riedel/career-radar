package com.careerradar.search;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.support.CronExpression;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.careerradar.servicio.Conflicto;
import com.careerradar.servicio.NoEncontrado;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@RestController
public class SearchController {

    private static final ZoneId MADRID = ZoneId.of("Europe/Madrid");

    private final JobSourceRepository sources;
    private final SearchRunner runner;
    private final boolean scheduled;
    private final String cron;

    public SearchController(JobSourceRepository sources, SearchRunner runner,
            @Value("${career-radar.search.enabled:false}") boolean scheduled,
            @Value("${career-radar.search.cron:0 0 8,14,20 * * *}") String cron) {
        this.sources = sources;
        this.runner = runner;
        this.scheduled = scheduled;
        this.cron = cron;
    }

    /**
     * The small "last update" note in the page corner. lastSearchAt is null before the first run;
     * nextSearchAt is null when automatic searches are off.
     */
    public record Freshness(LocalDateTime lastSearchAt, LocalDateTime nextSearchAt, int addedLast24h,
            int addedFromSheetLast24h) {
    }

    public record NewSource(@NotNull SourceKind kind, @NotBlank @Size(max = 200) String target,
            @Size(max = 100) String location) {
    }

    public record ActiveChange(@NotNull Boolean active) {
    }

    @GetMapping("/api/search/sources")
    public List<JobSource> list() {
        return sources.all();
    }

    @PostMapping("/api/search/sources")
    public ResponseEntity<JobSource> create(@Valid @RequestBody NewSource body) {
        String target = body.target().strip();
        if (body.kind().companyBoard()) {
            target = GreenhouseClient.slugOrInvalid(target);
        }
        String location = body.location() == null || body.location().isBlank() ? null : body.location().strip();
        JobSource created = sources.create(body.kind(), target, body.kind().acceptsLocation() ? location : null)
                .orElseThrow(() -> new Conflicto("Esa fuente ya existe"));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PatchMapping("/api/search/sources/{id}")
    public JobSource setActive(@PathVariable int id, @Valid @RequestBody ActiveChange body) {
        return sources.setActive(id, body.active()).orElseThrow(() -> new NoEncontrado("No existe la fuente " + id));
    }

    @GetMapping("/api/search/freshness")
    public Freshness freshness() {
        LocalDateTime now = LocalDateTime.now();
        int[] added = sources.offersAddedSince(now.minusHours(24));
        LocalDateTime next = null;
        if (scheduled) {
            ZonedDateTime n = CronExpression.parse(cron).next(ZonedDateTime.now(MADRID));
            next = n == null ? null : n.withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
        }
        return new Freshness(sources.lastRunAt().orElse(null), next, added[0], added[1]);
    }

    @GetMapping("/api/search/status")
    public SearchRunner.Status status() {
        return runner.status();
    }

    /** Starts a run in the background and answers at once (202); 409 if one is already running. */
    @PostMapping("/api/search/run")
    public ResponseEntity<SearchRunner.Status> run() {
        if (!runner.tryStart()) {
            throw new Conflicto("Ya hay una búsqueda en marcha");
        }
        Thread.ofVirtual().name("search-run").start(runner::runStarted);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(runner.status());
    }
}
