package com.careerradar.search;

import static com.careerradar.search.PoliteHttp.text;

import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;

/** Public Lever Postings API of one company (no key). */
@Component
class LeverClient implements SourceClient {

    private final PoliteHttp http;
    private final String baseUrl;

    LeverClient(PoliteHttp http, @Value("${career-radar.search.lever.base-url:https://api.lever.co}") String baseUrl) {
        this.http = http;
        this.baseUrl = baseUrl;
    }

    @Override
    public SourceKind kind() {
        return SourceKind.LEVER;
    }

    @Override
    public boolean configured() {
        return true;
    }

    @Override
    public List<FoundJob> fetch(JobSource source) throws SourceException {
        JsonNode root = http.getJson(baseUrl + "/v0/postings/" + GreenhouseClient.slug(source.target()) + "?mode=json");
        List<FoundJob> jobs = new ArrayList<>();
        for (JsonNode p : root) {
            StringBuilder description = new StringBuilder();
            append(description, text(p, "descriptionPlain"));
            for (JsonNode list : p.path("lists")) {
                append(description, text(list, "text"));
                append(description, Html.toText(text(list, "content")));
            }
            append(description, text(p, "additionalPlain"));
            String workplace = text(p, "workplaceType");
            String location = text(p.path("categories"), "location");
            if ("remote".equalsIgnoreCase(workplace)) {
                location = location == null ? "Remote" : location + " (Remote)";
            }
            jobs.add(new FoundJob(text(p, "hostedUrl"), capitalize(source.target()), text(p, "text"),
                    description.isEmpty() ? null : description.toString(), location,
                    text(p, "applyUrl") != null ? text(p, "applyUrl") : text(p, "hostedUrl"),
                    Dates.epochMillis(p.path("createdAt").asLong(0)), null));
        }
        return jobs;
    }

    private static String capitalize(String slug) {
        String s = slug.strip();
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static void append(StringBuilder sb, String s) {
        if (s != null) {
            if (!sb.isEmpty()) {
                sb.append('\n');
            }
            sb.append(s);
        }
    }
}
