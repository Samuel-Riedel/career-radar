package com.careerradar.search;

import static com.careerradar.search.PoliteHttp.text;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;

/** Jooble REST API (https://jooble.org/api/about). The key goes in the URL path, as Jooble documents. */
@Component
class JoobleClient implements SourceClient {

    private final PoliteHttp http;
    private final String baseUrl;
    private final String apiKey;
    private final int pages;

    JoobleClient(PoliteHttp http,
            @Value("${career-radar.search.jooble.base-url:https://jooble.org}") String baseUrl,
            @Value("${career-radar.search.jooble.api-key:}") String apiKey,
            @Value("${career-radar.search.pages:2}") int pages) {
        this.http = http;
        this.baseUrl = baseUrl;
        this.apiKey = apiKey;
        this.pages = pages;
    }

    @Override
    public SourceKind kind() {
        return SourceKind.JOOBLE;
    }

    @Override
    public boolean configured() {
        return !apiKey.isBlank();
    }

    @Override
    public List<FoundJob> fetch(JobSource source) throws SourceException {
        List<FoundJob> jobs = new ArrayList<>();
        for (int page = 1; page <= pages; page++) {
            Map<String, String> body = new LinkedHashMap<>();
            body.put("keywords", source.target());
            if (source.location() != null) {
                body.put("location", source.location());
            }
            body.put("page", String.valueOf(page));
            JsonNode list = http.postJson(baseUrl + "/api/" + apiKey, body).path("jobs");
            for (JsonNode j : list) {
                String link = text(j, "link");
                jobs.add(new FoundJob(link, text(j, "company"), Html.toText(text(j, "title")),
                        Html.toText(text(j, "snippet")), text(j, "location"), link, Dates.iso(text(j, "updated")),
                        domain(text(j, "source"))));
            }
            if (list.isEmpty()) {
                break;
            }
        }
        return jobs;
    }

    /** Jooble's "source" is the original site, e.g. "jobleads.com" or "https://www.x.es". */
    static String domain(String source) {
        if (source == null) {
            return null;
        }
        String s = source.strip().toLowerCase();
        try {
            String host = URI.create(s.contains("://") ? s : "https://" + s).getHost();
            return host == null ? null : host.replaceFirst("^www\\.", "");
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
