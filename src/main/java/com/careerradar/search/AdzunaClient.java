package com.careerradar.search;

import static com.careerradar.search.PoliteHttp.text;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;

/**
 * Adzuna search API (https://developer.adzuna.com), Spanish site. Only the text fields are used:
 * Adzuna's salary numbers can be its own estimates ("salary_is_predicted"), so they are ignored
 * and the analyser only reads a salary written in the offer text.
 */
@Component
class AdzunaClient implements SourceClient {

    private final PoliteHttp http;
    private final String baseUrl;
    private final String appId;
    private final String appKey;
    private final int pages;

    AdzunaClient(PoliteHttp http,
            @Value("${career-radar.search.adzuna.base-url:https://api.adzuna.com}") String baseUrl,
            @Value("${career-radar.search.adzuna.app-id:}") String appId,
            @Value("${career-radar.search.adzuna.app-key:}") String appKey,
            @Value("${career-radar.search.pages:2}") int pages) {
        this.http = http;
        this.baseUrl = baseUrl;
        this.appId = appId;
        this.appKey = appKey;
        this.pages = pages;
    }

    @Override
    public SourceKind kind() {
        return SourceKind.ADZUNA;
    }

    @Override
    public boolean configured() {
        return !appId.isBlank() && !appKey.isBlank();
    }

    @Override
    public List<FoundJob> fetch(JobSource source) throws SourceException {
        List<FoundJob> jobs = new ArrayList<>();
        for (int page = 1; page <= pages; page++) {
            StringBuilder url = new StringBuilder(baseUrl).append("/v1/api/jobs/es/search/").append(page)
                    .append("?app_id=").append(enc(appId)).append("&app_key=").append(enc(appKey))
                    .append("&results_per_page=50&max_days_old=30&sort_by=date")
                    .append("&what=").append(enc(source.target()));
            if (source.location() != null) {
                url.append("&where=").append(enc(source.location()));
            }
            JsonNode results = http.getJson(url.toString()).path("results");
            for (JsonNode r : results) {
                String link = text(r, "redirect_url");
                jobs.add(new FoundJob(link, text(r.path("company"), "display_name"), Html.toText(text(r, "title")),
                        Html.toText(text(r, "description")), text(r.path("location"), "display_name"), link,
                        Dates.iso(text(r, "created")), null));
            }
            if (results.size() < 50) {
                break;
            }
        }
        return jobs;
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}
