package com.careerradar.search;

import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.careerradar.analisis.ListaNegraDominios;
import com.careerradar.analisis.OfertaEntrada;
import com.careerradar.persistencia.OfertaRepositorio;
import com.careerradar.servicio.OfertaServicio;
import com.careerradar.servicio.ResultadoRegistro;

/**
 * Runs every active source and stores what it finds through the normal registration path
 * (exclusion filters, category, score, duplicate check), exactly like an offer added by hand.
 * It only reads offers: it never applies, never logs in and never sends anything.
 */
@Service
public class SearchRunner {

    private static final Logger log = LoggerFactory.getLogger(SearchRunner.class);
    /** Upper bound of offers handled per source and run, so one big board cannot flood the queue. */
    static final int MAX_PER_SOURCE = 150;

    private final JobSourceRepository sources;
    private final OfertaServicio offers;
    private final ListaNegraDominios blocked;
    private final Map<SourceKind, SourceClient> clients = new EnumMap<>(SourceKind.class);
    private final AtomicBoolean running = new AtomicBoolean();
    private volatile LocalDateTime lastStartedAt;
    private volatile LocalDateTime lastFinishedAt;
    private volatile Summary lastSummary;

    public SearchRunner(JobSourceRepository sources, OfertaServicio offers, ListaNegraDominios blocked,
            List<SourceClient> clientList) {
        this.sources = sources;
        this.offers = offers;
        this.blocked = blocked;
        clientList.forEach(c -> clients.put(c.kind(), c));
    }

    /** Totals of one run. */
    public record Summary(int sources, int found, int created, int duplicates, int excluded, int skipped, int failedSources) {
    }

    public record Status(boolean running, LocalDateTime lastStartedAt, LocalDateTime lastFinishedAt, Summary lastSummary,
            Map<SourceKind, Boolean> keysConfigured) {
    }

    public Status status() {
        Map<SourceKind, Boolean> keys = new EnumMap<>(SourceKind.class);
        clients.forEach((k, c) -> keys.put(k, c.configured()));
        return new Status(running.get(), lastStartedAt, lastFinishedAt, lastSummary, keys);
    }

    /** False (and does nothing) if a run is already in progress. */
    public boolean tryStart() {
        return running.compareAndSet(false, true);
    }

    /** Runs all active sources. Call {@link #tryStart()} first; this always releases the lock. */
    public Summary runStarted() {
        lastStartedAt = LocalDateTime.now();
        try {
            int found = 0, created = 0, duplicates = 0, excluded = 0, skipped = 0, failed = 0;
            List<JobSource> active = sources.active();
            for (JobSource source : active) {
                SourceResult r = runOne(source);
                found += r.found;
                created += r.created;
                duplicates += r.duplicates;
                excluded += r.excluded;
                skipped += r.skipped;
                if (r.failed) {
                    failed++;
                }
            }
            Summary summary = new Summary(active.size(), found, created, duplicates, excluded, skipped, failed);
            lastSummary = summary;
            log.info("Search finished: {}", summary);
            return summary;
        } finally {
            lastFinishedAt = LocalDateTime.now();
            running.set(false);
        }
    }

    /** tryStart + runStarted; null if another run was in progress. */
    public Summary runAll() {
        return tryStart() ? runStarted() : null;
    }

    private static final class SourceResult {
        int found, created, duplicates, excluded, skipped;
        /** Why offers were excluded, with counts, for the source's last message. */
        final java.util.Map<String, Integer> reasons = new java.util.TreeMap<>();

        void exclude(String reason) {
            excluded++;
            reasons.merge(reason, 1, Integer::sum);
        }
        boolean failed;
    }

    private SourceResult runOne(JobSource source) {
        SourceResult r = new SourceResult();
        SourceClient client = clients.get(source.kind());
        if (client == null || !client.configured()) {
            sources.recordRun(source.id(), "NO_KEY", "Falta la clave de la API en .env", null, null);
            return r;
        }
        List<FoundJob> jobs;
        try {
            jobs = client.fetch(source);
        } catch (SourceException e) {
            r.failed = true;
            sources.recordRun(source.id(), e.blocked() ? "BLOCKED" : "ERROR", e.getMessage(), null, null);
            log.warn("Source {} {} failed: {}", source.kind(), source.target(), e.getMessage());
            return r;
        } catch (RuntimeException e) {
            r.failed = true;
            sources.recordRun(source.id(), "ERROR", "Error inesperado: " + e.getClass().getSimpleName(), null, null);
            log.warn("Source {} {} failed", source.kind(), source.target(), e);
            return r;
        }
        List<String> blockedDomains = blocked.dominiosActivos();
        for (FoundJob job : jobs.stream().limit(MAX_PER_SOURCE).toList()) {
            if (source.kind().filtersByLocation() && !LocationFilter.relevant(job.location())) {
                r.skipped++;
                continue;
            }
            r.found++;
            if (isBlocked(job.sourceDomain(), blockedDomains)) {
                r.exclude("dominio bloqueado");
                continue;
            }
            ResultadoRegistro result = register(source, job);
            switch (result == null ? null : result.resultado()) {
                case CREADA -> r.created++;
                case DUPLICADA -> r.duplicates++;
                case EXCLUIDA -> r.exclude(reason(result.motivos()));
                case null -> r.skipped++;
            }
        }
        String why = r.reasons.isEmpty() ? "" : r.reasons.entrySet().stream()
                .map(e -> e.getKey() + " " + e.getValue()).collect(java.util.stream.Collectors.joining(", ", " (", ")"));
        String message = "%d encontradas, %d nuevas, %d ya estaban, %d descartadas por filtros%s%s".formatted(
                r.found, r.created, r.duplicates, r.excluded, why,
                r.skipped > 0 ? ", %d fuera de zona o incompletas".formatted(r.skipped) : "");
        sources.recordRun(source.id(), "OK", message, r.found, r.created);
        return r;
    }

    /** "SIN_PERFIL: ..." -> "sin categoría"; the first reason of an excluded offer, in a few words. */
    static String reason(List<String> motivos) {
        String first = motivos == null || motivos.isEmpty() ? "" : motivos.getFirst();
        String code = first.contains(":") ? first.substring(0, first.indexOf(':')).strip() : first.strip();
        return switch (code) {
            case "SIN_PERFIL" -> "sin categoría";
            case "CATEGORIA_INACTIVA" -> "categoría desactivada";
            case "DOMINIO_BLOQUEADO" -> "dominio bloqueado";
            case "" -> "otro motivo";
            default -> code.toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
        };
    }

    private ResultadoRegistro register(JobSource source, FoundJob job) {
        OfertaEntrada entry;
        try {
            entry = new OfertaEntrada(job.url(), source.kind().portalName(), job.company(), job.title(),
                    job.description(), job.location());
        } catch (RuntimeException e) {
            return null; // missing url, company or title: nothing is invented to fill it
        }
        try {
            return offers.registrar(entry, new OfertaRepositorio.DatosEnvio(source.kind().channel().name(),
                    job.applyUrl(), null, job.published()));
        } catch (RuntimeException e) {
            log.warn("Could not store offer {}: {}", job.url(), e.getMessage());
            return null;
        }
    }

    static boolean isBlocked(String domain, List<String> blockedDomains) {
        if (domain == null) {
            return false;
        }
        String d = domain.toLowerCase();
        return blockedDomains.stream().anyMatch(b -> d.equals(b) || d.endsWith("." + b));
    }
}
