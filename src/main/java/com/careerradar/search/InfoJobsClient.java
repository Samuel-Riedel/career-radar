package com.careerradar.search;

import static com.careerradar.search.PoliteHttp.text;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;

/**
 * InfoJobs official API (https://developer.infojobs.net, operation "get/offer", public, no user
 * consent). Authenticates as an app with HTTP Basic (client id and secret from .env), never with
 * the candidate's InfoJobs account, and never applies.
 * <p>
 * Only the offer list is read (one request per page of up to 50 offers), not each offer's detail,
 * so the text is the title, the minimum requirements and InfoJobs' own fields (experience,
 * contract, workday, telework, salary) written as InfoJobs gives them. The salary employers
 * publish there is real, so it is written as text and the normal salary reader picks it up.
 */
@Component
class InfoJobsClient implements SourceClient {

    private static final int PER_PAGE = 50;

    private final PoliteHttp http;
    private final String baseUrl;
    private final String clientId;
    private final String clientSecret;
    private final int pages;

    InfoJobsClient(PoliteHttp http,
            @Value("${career-radar.search.infojobs.base-url:https://api.infojobs.net}") String baseUrl,
            @Value("${career-radar.search.infojobs.client-id:}") String clientId,
            @Value("${career-radar.search.infojobs.client-secret:}") String clientSecret,
            @Value("${career-radar.search.pages:2}") int pages) {
        this.http = http;
        this.baseUrl = baseUrl;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.pages = pages;
    }

    @Override
    public SourceKind kind() {
        return SourceKind.INFOJOBS;
    }

    @Override
    public boolean configured() {
        return !clientId.isBlank() && !clientSecret.isBlank();
    }

    @Override
    public List<FoundJob> fetch(JobSource source) throws SourceException {
        String auth = "Basic " + Base64.getEncoder()
                .encodeToString((clientId + ":" + clientSecret).getBytes(StandardCharsets.UTF_8));
        List<FoundJob> jobs = new ArrayList<>();
        for (int page = 1; page <= pages; page++) {
            StringBuilder url = new StringBuilder(baseUrl).append("/api/9/offer?q=")
                    .append(URLEncoder.encode(source.target(), StandardCharsets.UTF_8))
                    .append("&maxResults=").append(PER_PAGE).append("&page=").append(page);
            String province = provinceSlug(source.location());
            if (province != null) {
                url.append("&province=").append(URLEncoder.encode(province, StandardCharsets.UTF_8));
            }
            JsonNode root = http.getJson(url.toString(), auth);
            JsonNode offers = root.path("offers");
            for (JsonNode o : offers) {
                jobs.add(toJob(o));
            }
            if (offers.size() < PER_PAGE || page >= root.path("totalPages").asInt(1)) {
                break;
            }
        }
        return jobs;
    }

    /** "Barcelona" -> "barcelona", "Santa Cruz de Tenerife" -> "santa-cruz-de-tenerife" (InfoJobs dictionary keys). */
    static String provinceSlug(String place) {
        if (place == null || place.isBlank()) {
            return null;
        }
        String plain = Normalizer.normalize(place.strip().toLowerCase(), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return plain.replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
    }

    static FoundJob toJob(JsonNode o) {
        StringBuilder text = new StringBuilder();
        line(text, "Experiencia mínima", value(o, "experienceMin"));
        line(text, "Contrato", value(o, "contractType"));
        line(text, "Jornada", value(o, "workDay"));
        line(text, "Modalidad", value(o, "teleworking"));
        line(text, "Estudios mínimos", value(o, "study"));
        line(text, "Salario", salary(o));
        line(text, "Requisitos mínimos", text(o, "requirementMin"));
        String url = text(o, "link");
        return new FoundJob(url, text(o.path("author"), "name"), text(o, "title"),
                text.isEmpty() ? null : text.toString().strip(), location(o), url, date(text(o, "published")), null);
    }

    /** InfoJobs' own salary text, or its min/max values with the period, exactly as published. */
    static String salary(JsonNode o) {
        String description = text(o, "salaryDescription");
        if (description != null) {
            return description;
        }
        String min = value(o, "salaryMin");
        String max = value(o, "salaryMax");
        String period = value(o, "salaryPeriod");
        if (min == null && max == null) {
            return null;
        }
        String amount = min != null && max != null ? min + " - " + max : (min != null ? min : max);
        return period == null ? amount : amount + " " + period;
    }

    static String location(JsonNode o) {
        String city = text(o, "city");
        String province = value(o, "province");
        String place = city == null ? province
                : (province == null || city.equalsIgnoreCase(province) ? city : city + ", " + province);
        String telework = value(o, "teleworking");
        if (telework == null) {
            return place;
        }
        return place == null ? telework : place + " (" + telework + ")";
    }

    /** InfoJobs dictionary fields are {"id": .., "value": ".."}; "(seleccionar)" and the like mean not given. */
    private static String value(JsonNode o, String field) {
        String v = text(o.path(field), "value");
        if (v == null || v.startsWith("(") || v.equalsIgnoreCase("Sin especificar") || v.equals("-")) {
            return null;
        }
        return v;
    }

    private static void line(StringBuilder text, String label, String value) {
        if (value != null) {
            text.append(label).append(": ").append(value).append('\n');
        }
    }

    private static LocalDate date(String iso) {
        if (iso == null || iso.length() < 10) {
            return null;
        }
        try {
            return LocalDate.parse(iso.substring(0, 10));
        } catch (RuntimeException e) {
            return null;
        }
    }
}
