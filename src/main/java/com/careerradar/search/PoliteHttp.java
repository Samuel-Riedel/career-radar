package com.careerradar.search;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * The only way the search talks to the outside world. Rules, so no site ever sees a
 * misbehaving bot:
 * <ul>
 * <li>an honest User-Agent that says what this is and links to the repo;</li>
 * <li>at least {@code delayMs} between any two requests (one request at a time);</li>
 * <li>no cookies, no login, no CAPTCHA handling;</li>
 * <li>429 / 403 / 401 stop that source for the run ({@link SourceException#blocked()}): no retries.</li>
 * </ul>
 */
@Component
public class PoliteHttp {

    static final String USER_AGENT = "career-radar/0.1 (personal job search; https://github.com/Samuel-Riedel/career-radar)";

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private final ObjectMapper json;
    private final long delayMs;
    private long lastRequestAt;

    public PoliteHttp(ObjectMapper json, @Value("${career-radar.search.delay-ms:2000}") long delayMs) {
        this.json = json;
        this.delayMs = delayMs;
    }

    public JsonNode getJson(String url) throws SourceException {
        return send(base(url).GET().build());
    }

    /** GET with an Authorization header (InfoJobs uses HTTP Basic with the app's client id and secret). */
    public JsonNode getJson(String url, String authorization) throws SourceException {
        return send(base(url).header("Authorization", authorization).GET().build());
    }

    public JsonNode postJson(String url, Object body) throws SourceException {
        return send(base(url).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build());
    }

    private static HttpRequest.Builder base(String url) {
        return HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(30))
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json");
    }

    private JsonNode send(HttpRequest request) throws SourceException {
        String text = sendForText(request);
        try {
            return json.readTree(text);
        } catch (RuntimeException e) {
            throw new SourceException("La respuesta no es JSON válido", e);
        }
    }

    /** GET of a text document (Feina Activa publishes an XML file), with the same pacing and error rules. */
    public String getText(String url, String accept) throws SourceException {
        return sendForText(HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(120))
                .header("User-Agent", USER_AGENT)
                .header("Accept", accept)
                .GET().build());
    }

    private synchronized String sendForText(HttpRequest request) throws SourceException {
        waitTurn();
        HttpResponse<String> response;
        try {
            response = client.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new SourceException("No se pudo conectar: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SourceException("Interrumpido", e);
        } finally {
            lastRequestAt = System.currentTimeMillis();
        }
        int status = response.statusCode();
        if (status == 429 || status == 403 || status == 401) {
            throw new SourceException("El sitio respondió " + status + " (límite o acceso denegado): se para esta fuente", true);
        }
        if (status == 404) {
            throw new SourceException("No existe (404): revisa el nombre del tablero o la búsqueda", false);
        }
        if (status >= 400) {
            throw new SourceException("Respuesta " + status, false);
        }
        return response.body();
    }

    private void waitTurn() throws SourceException {
        long wait = lastRequestAt + delayMs - System.currentTimeMillis();
        if (wait > 0) {
            try {
                Thread.sleep(wait);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new SourceException("Interrumpido", e);
            }
        }
    }

    /** Text of a field, or null when it is missing, null or blank. */
    static String text(JsonNode node, String field) {
        JsonNode v = node.path(field);
        if (v.isMissingNode() || v.isNull()) {
            return null;
        }
        String s = v.asString();
        return s == null || s.isBlank() ? null : s.strip();
    }
}
