package com.careerradar.search;

import static com.careerradar.search.PoliteHttp.text;

import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;

/** Public Greenhouse Job Board API of one company (no key: it exists for job aggregation). */
@Component
class GreenhouseClient implements SourceClient {

    private final PoliteHttp http;
    private final String baseUrl;

    GreenhouseClient(PoliteHttp http,
            @Value("${career-radar.search.greenhouse.base-url:https://boards-api.greenhouse.io}") String baseUrl) {
        this.http = http;
        this.baseUrl = baseUrl;
    }

    @Override
    public SourceKind kind() {
        return SourceKind.GREENHOUSE;
    }

    @Override
    public boolean configured() {
        return true;
    }

    @Override
    public List<FoundJob> fetch(JobSource source) throws SourceException {
        JsonNode root = http.getJson(baseUrl + "/v1/boards/" + slug(source.target()) + "/jobs?content=true");
        List<FoundJob> jobs = new ArrayList<>();
        for (JsonNode j : root.path("jobs")) {
            String url = text(j, "absolute_url");
            String company = text(j, "company_name");
            jobs.add(new FoundJob(url, company != null ? company : source.target(), text(j, "title"),
                    Html.toText(text(j, "content")), text(j.path("location"), "name"), url,
                    Dates.iso(text(j, "first_published") != null ? text(j, "first_published") : text(j, "updated_at")),
                    null));
        }
        return jobs;
    }

    /** For the API: a valid slug, or a 400 with the reason. */
    static String slugOrInvalid(String target) {
        try {
            return slug(fromBoardUrl(target));
        } catch (SourceException e) {
            throw new com.careerradar.servicio.PeticionInvalida(e.getMessage());
        }
    }

    /**
     * A pasted careers link becomes its board name, so the link can be pasted whole:
     * "https://job-boards.greenhouse.io/wallapop/jobs/123" -> "wallapop",
     * "https://jobs.lever.co/lodgify" -> "lodgify", "https://jobs.ashbyhq.com/capchase/abc" -> "capchase".
     * Anything that is not a link is returned unchanged.
     */
    static String fromBoardUrl(String target) {
        String t = target.strip();
        if (!t.matches("(?i)https?://.*")) {
            return t;
        }
        try {
            java.net.URI uri = java.net.URI.create(t);
            String query = uri.getQuery();
            if (query != null) {                                  // boards.greenhouse.io/embed/job_board?for=acme
                for (String part : query.split("&")) {
                    if (part.startsWith("for=")) {
                        return part.substring(4);
                    }
                }
            }
            String path = uri.getPath() == null ? "" : uri.getPath().replaceAll("^/+", "");
            return path.isEmpty() ? t : path.split("/")[0];
        } catch (IllegalArgumentException e) {
            return t;
        }
    }

    /** Board names are simple slugs; anything else is refused so nothing odd ends up in the URL. */
    static String slug(String target) throws SourceException {
        String s = target.strip().toLowerCase();
        if (!s.matches("[a-z0-9][a-z0-9._-]{0,99}") || s.contains("..")) {
            throw new SourceException("Nombre de tablero no válido: " + target, false);
        }
        return s;
    }
}
