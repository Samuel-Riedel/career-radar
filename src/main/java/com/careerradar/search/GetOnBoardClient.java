package com.careerradar.search;

import static com.careerradar.search.PoliteHttp.text;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;

/**
 * Get on Board public API (https://www.getonbrd.com/api/v0, no key). Its robots.txt allows
 * search use (Content-Signal search=yes) and only forbids AI training, which this does not do.
 * <p>
 * Salaries in the API are structured numbers (usually USD per month); they are not used: only a
 * salary written in the offer text is read. The seniority Get on Board assigns is added to the
 * text as written, so the level detector can read it.
 */
@Component
class GetOnBoardClient implements SourceClient {

    /** Get on Board seniority ids (GET /api/v0/seniorities). */
    static final Map<Integer, String> SENIORITY = Map.of(
            1, "Sin experiencia", 2, "Junior", 3, "Semi Senior", 4, "Senior", 5, "Senior (Expert)");

    private static final int PER_PAGE = 50;

    private final PoliteHttp http;
    private final String baseUrl;
    private final int pages;

    GetOnBoardClient(PoliteHttp http,
            @Value("${career-radar.search.getonbrd.base-url:https://www.getonbrd.com}") String baseUrl,
            @Value("${career-radar.search.pages:2}") int pages) {
        this.http = http;
        this.baseUrl = baseUrl;
        this.pages = pages;
    }

    @Override
    public SourceKind kind() {
        return SourceKind.GETONBRD;
    }

    @Override
    public boolean configured() {
        return true;
    }

    @Override
    public List<FoundJob> fetch(JobSource source) throws SourceException {
        List<FoundJob> jobs = new ArrayList<>();
        for (int page = 1; page <= pages; page++) {
            String url = baseUrl + "/api/v0/search/jobs?query=" + URLEncoder.encode(source.target(), StandardCharsets.UTF_8)
                    + "&per_page=" + PER_PAGE + "&page=" + page + "&expand=" + URLEncoder.encode("[\"company\"]", StandardCharsets.UTF_8);
            JsonNode root = http.getJson(url);
            JsonNode data = root.path("data");
            for (JsonNode j : data) {
                jobs.add(toJob(j));
            }
            int totalPages = root.path("meta").path("total_pages").asInt(1);
            if (data.size() < PER_PAGE || page >= totalPages) {
                break;
            }
        }
        return jobs;
    }

    static FoundJob toJob(JsonNode j) {
        JsonNode a = j.path("attributes");
        String url = text(j.path("links"), "public_url");
        StringBuilder text = new StringBuilder();
        String level = SENIORITY.get(a.path("seniority").path("data").path("id").asInt(0));
        if (level != null) {
            text.append("Nivel: ").append(level).append('\n');
        }
        for (String field : List.of("description", "functions", "desirable", "benefits")) {
            String part = Html.toText(text(a, field));
            if (part != null) {
                text.append(part).append('\n');
            }
        }
        return new FoundJob(url, text(a.path("company").path("data").path("attributes"), "name"), text(a, "title"),
                text.isEmpty() ? null : text.toString().strip(), location(a), url,
                Dates.epochMillis(a.path("published_at").asLong(0) * 1000), null);
    }

    /**
     * "Remote" plus what kind of remote, or the countries. "remote_local" means remote inside the
     * company's own country, so it is not presented as open to Spain.
     */
    static String location(JsonNode a) {
        List<String> countries = new ArrayList<>();
        for (JsonNode c : a.path("countries")) {
            if (!c.asString().isBlank() && !"Remote".equalsIgnoreCase(c.asString())) {
                countries.add(c.asString());
            }
        }
        String where = String.join(", ", countries);
        if (!a.path("remote").asBoolean(false)) {
            return where.isEmpty() ? null : where;
        }
        String modality = text(a, "remote_modality");
        String kind = "fully_remote".equals(modality) ? "Remote (worldwide)"
                : "remote_local".equals(modality) ? "Remote (local, company's country)" : "Remote";
        return where.isEmpty() ? kind : kind + " - " + where;
    }
}
