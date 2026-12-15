package com.careerradar.search;

import static com.careerradar.search.PoliteHttp.text;

import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;

/**
 * Public Ashby job board of one company: Ashby's documented job posting API
 * (GET https://api.ashbyhq.com/posting-api/job-board/{board}), meant for companies' careers pages,
 * no key. Offers are later kept only when in Barcelona, Spain or remote.
 * <p>
 * The salary is used only when the company chose to show it on its postings
 * ({@code shouldDisplayCompensationOnJobPostings}); it is then added to the text as published.
 */
@Component
class AshbyClient implements SourceClient {

    private final PoliteHttp http;
    private final String baseUrl;

    AshbyClient(PoliteHttp http,
            @Value("${career-radar.search.ashby.base-url:https://api.ashbyhq.com}") String baseUrl) {
        this.http = http;
        this.baseUrl = baseUrl;
    }

    @Override
    public SourceKind kind() {
        return SourceKind.ASHBY;
    }

    @Override
    public boolean configured() {
        return true;
    }

    @Override
    public List<FoundJob> fetch(JobSource source) throws SourceException {
        String board = GreenhouseClient.slug(source.target());
        JsonNode root = http.getJson(baseUrl + "/posting-api/job-board/" + board + "?includeCompensation=true");
        List<FoundJob> jobs = new ArrayList<>();
        for (JsonNode j : root.path("jobs")) {
            if (j.path("isListed").asBoolean(true)) {
                jobs.add(toJob(j, board));
            }
        }
        return jobs;
    }

    static FoundJob toJob(JsonNode j, String board) {
        StringBuilder text = new StringBuilder();
        String plain = text(j, "descriptionPlain");
        text.append(plain != null ? plain : orEmpty(Html.toText(text(j, "descriptionHtml"))));
        if (j.path("shouldDisplayCompensationOnJobPostings").asBoolean(false)) {
            String pay = text(j.path("compensation"), "compensationTierSummary");
            if (pay != null) {
                text.append("\nSalario: ").append(pay);
            }
        }
        String employment = text(j, "employmentType");
        if (employment != null) {
            text.append("\nTipo de empleo: ").append(employment);
        }
        String url = text(j, "jobUrl");
        String apply = text(j, "applyUrl");
        String body = text.toString().strip();
        return new FoundJob(url, LeverClient.capitalize(board), text(j, "title"), body.isEmpty() ? null : body,
                location(j), apply != null ? apply : url, Dates.iso(text(j, "publishedAt")), null);
    }

    /** Main location, other locations and the workplace type: "Barcelona; Madrid (Hybrid)". */
    static String location(JsonNode j) {
        List<String> places = new ArrayList<>();
        String main = text(j, "location");
        if (main != null) {
            places.add(main);
        }
        for (JsonNode s : j.path("secondaryLocations")) {
            String other = text(s, "location");
            if (other != null && !places.contains(other)) {
                places.add(other);
            }
        }
        String where = String.join("; ", places);
        String type = text(j, "workplaceType");
        if (type == null && j.path("isRemote").asBoolean(false)) {
            type = "Remote";
        }
        if (type == null) {
            return where.isEmpty() ? null : where;
        }
        return where.isEmpty() ? type : where + " (" + type + ")";
    }

    private static String orEmpty(String s) {
        return s == null ? "" : s;
    }
}
