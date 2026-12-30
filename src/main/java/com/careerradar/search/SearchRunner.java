package com.careerradar.search;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.careerradar.analisis.ListaNegraDominios;
import com.careerradar.analisis.OfertaEntrada;
import com.careerradar.analisis.PerfilesCandidato;
import com.careerradar.persistencia.OfertaRepositorio;
import com.careerradar.servicio.OfertaServicio;
import com.careerradar.servicio.ResultadoRegistro;

/**
 * Runs the active sources of every active user and stores what each one finds in its owner's list, through the normal registration path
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
    private final PerfilesCandidato profiles;
    private final Map<SourceKind, SourceClient> clients = new EnumMap<>(SourceKind.class);
    private final AtomicBoolean running = new AtomicBoolean();
    /** Each user's last run since the application started. */
    private final Map<Integer, LastRun> lastRuns = new ConcurrentHashMap<>();

    public SearchRunner(JobSourceRepository sources, OfertaServicio offers, ListaNegraDominios blocked,
            PerfilesCandidato profiles, List<SourceClient> clientList) {
        this.sources = sources;
        this.offers = offers;
        this.blocked = blocked;
        this.profiles = profiles;
        clientList.forEach(c -> clients.put(c.kind(), c));
    }

    /** Totals of one run: of one user or, for the log, of everyone. Each user's source counts as one. */
    public record Summary(int sources, int found, int created, int duplicates, int excluded, int skipped, int failedSources) {

        static final Summary EMPTY = new Summary(0, 0, 0, 0, 0, 0, 0);

        private Summary plus(SourceResult r) {
            return new Summary(sources + 1, found + r.found, created + r.created, duplicates + r.duplicates,
                    excluded + r.excluded, skipped + r.skipped, failedSources + (r.failed ? 1 : 0));
        }
    }

    private record LastRun(LocalDateTime startedAt, LocalDateTime finishedAt, Summary summary) {
    }

    /** What a user sees: whether a run is going on (whoever started it) and how their own last one went. */
    public record Status(boolean running, LocalDateTime lastStartedAt, LocalDateTime lastFinishedAt, Summary lastSummary,
            Map<SourceKind, Boolean> keysConfigured) {
    }

    public Status status(int userId) {
        Map<SourceKind, Boolean> keys = new EnumMap<>(SourceKind.class);
        clients.forEach((k, c) -> keys.put(k, c.configured()));
        LastRun last = lastRuns.getOrDefault(userId, new LastRun(null, null, null));
        return new Status(running.get(), last.startedAt(), last.finishedAt(), last.summary(), keys);
    }

    /** False (and does nothing) if a run is already in progress. */
    public boolean tryStart() {
        return running.compareAndSet(false, true);
    }

    /** Runs the sources of every active user. Call {@link #tryStart()} first; this always releases the lock. */
    public Summary runStarted() {
        return runStarted(sources::activeOfEveryUser, null);
    }

    /** Runs only the sources of one user. Call {@link #tryStart()} first; this always releases the lock. */
    public Summary runStartedFor(int userId) {
        return runStarted(() -> sources.activeOf(userId), userId);
    }

    private Summary runStarted(Supplier<List<JobSource>> toRun, Integer onlyUser) {
        LocalDateTime startedAt = LocalDateTime.now();
        try {
            Map<Integer, Summary> byUser = new TreeMap<>();
            if (onlyUser != null) {
                byUser.put(onlyUser, Summary.EMPTY); // someone without sources also gets an answer
            }
            Collection<List<JobSource>> searches = groupIdentical(toRun.get());
            Summary total = Summary.EMPTY;
            for (List<JobSource> search : searches) {
                for (Map.Entry<JobSource, SourceResult> e : runOnce(search).entrySet()) {
                    int owner = e.getKey().userId();
                    byUser.put(owner, byUser.getOrDefault(owner, Summary.EMPTY).plus(e.getValue()));
                    total = total.plus(e.getValue());
                }
            }
            LocalDateTime finishedAt = LocalDateTime.now();
            byUser.forEach((user, summary) -> lastRuns.put(user, new LastRun(startedAt, finishedAt, summary)));
            log.info("Search finished: {} ({} different searches, {} users)", total, searches.size(), byUser.size());
            return total;
        } finally {
            running.set(false);
        }
    }

    /** tryStart + runStarted; null if another run was in progress. */
    public Summary runAll() {
        return tryStart() ? runStarted() : null;
    }

    /**
     * Sources that ask an API for exactly the same thing, in the order they came. Same key as
     * uq_job_sources_usuario without the user, so a group never has two sources of the same one.
     */
    static Collection<List<JobSource>> groupIdentical(List<JobSource> all) {
        record Key(SourceKind kind, String target, String location) {
        }
        Map<Key, List<JobSource>> groups = new LinkedHashMap<>();
        for (JobSource s : all) {
            Key key = new Key(s.kind(), s.target().strip().toLowerCase(Locale.ROOT),
                    s.location() == null ? "" : s.location().strip().toLowerCase(Locale.ROOT));
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(s);
        }
        return groups.values();
    }

    private static final class SourceResult {
        int found, created, duplicates, excluded, skipped;
        /** Why offers were excluded, with counts, for the source's last message. */
        final Map<String, Integer> reasons = new TreeMap<>();

        void exclude(String reason) {
            excluded++;
            reasons.merge(reason, 1, Integer::sum);
        }
        boolean failed;
    }

    /**
     * Calls the API ONCE for a group of identical sources (the free quotas are small) and stores the offers
     * separately for the owner of each one, with that user's categories and their own counters.
     */
    private Map<JobSource, SourceResult> runOnce(List<JobSource> identical) {
        JobSource search = identical.getFirst();
        SourceClient client = clients.get(search.kind());
        if (client == null || !client.configured()) {
            return notRun(identical, "NO_KEY", "Falta la clave de la API en .env", false);
        }
        List<FoundJob> jobs;
        try {
            jobs = client.fetch(search);
        } catch (SourceException e) {
            log.warn("Source {} {} failed: {}", search.kind(), search.target(), e.getMessage());
            return notRun(identical, e.blocked() ? "BLOCKED" : "ERROR", e.getMessage(), true);
        } catch (RuntimeException e) {
            log.warn("Source {} {} failed", search.kind(), search.target(), e);
            return notRun(identical, "ERROR", "Error inesperado: " + e.getClass().getSimpleName(), true);
        }
        Map<JobSource, SourceResult> results = new LinkedHashMap<>();
        identical.forEach(source -> results.put(source, store(source, jobs)));
        return results;
    }

    private Map<JobSource, SourceResult> notRun(List<JobSource> identical, String status, String message, boolean failed) {
        Map<JobSource, SourceResult> results = new LinkedHashMap<>();
        for (JobSource source : identical) {
            sources.recordRun(source, status, message, null, null);
            SourceResult r = new SourceResult();
            r.failed = failed;
            results.put(source, r);
        }
        return results;
    }

    /** Stores what a search found in the list of the source's owner. */
    private SourceResult store(JobSource source, List<FoundJob> jobs) {
        SourceResult r = new SourceResult();
        List<String> blockedDomains = blocked.dominiosActivos();
        String city = profiles.de(source.userId()).ciudadNormalizada();
        // The place is checked before the limit: a big company lists hundreds of jobs abroad before the ones here.
        List<FoundJob> relevant = source.kind().filtersByLocation()
                ? jobs.stream().filter(job -> LocationFilter.relevant(job.location(), city)).toList() : jobs;
        r.skipped += jobs.size() - relevant.size();
        for (FoundJob job : relevant.stream().limit(MAX_PER_SOURCE).toList()) {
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
        sources.recordRun(source, "OK", message, r.found, r.created);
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
            default -> code.toLowerCase(Locale.ROOT).replace('_', ' ');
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
            return offers.registrar(source.userId(), entry, new OfertaRepositorio.DatosEnvio(source.kind().channel().name(),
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
