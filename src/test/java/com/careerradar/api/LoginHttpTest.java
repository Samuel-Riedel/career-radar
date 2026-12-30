package com.careerradar.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import com.careerradar.auth.HashToken;

import jakarta.servlet.ServletContext;

/** The login as a browser does it, over real HTTP: MockMvc does not send the session cookie. */
@Import(BaseDatosDePrueba.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"career-radar.cvs.dir=target/cvs-de-prueba-inexistente", "server.address=127.0.0.1"})
class LoginHttpTest {

    @LocalServerPort
    int port;
    @Autowired
    DataSource dataSource;
    @Autowired
    ServletContext servletContext;

    private final CookieManager cookies = new CookieManager();
    private final HttpClient browser = HttpClient.newBuilder().cookieHandler(cookies).build();

    @BeforeEach
    void oneAdmin() {
        BaseDatosDePrueba.recrearEsquema(dataSource);
        new JdbcTemplate(dataSource).update("INSERT INTO usuarios (nombre_usuario, nombre_visible, hash_contrasena, es_admin) "
                + "VALUES ('samuel', 'Samuel', ?, TRUE)", PruebaApi.HASH_CLAVE);
    }

    private HttpResponse<String> send(String method, String path, String body, String csrf) throws Exception {
        HttpRequest.Builder r = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .header("Content-Type", "application/json").method(method, HttpRequest.BodyPublishers.ofString(body));
        if (csrf != null) {
            r.header("X-XSRF-TOKEN", csrf);
        }
        return browser.send(r.build(), HttpResponse.BodyHandlers.ofString());
    }

    private String cookie(String name) {
        return cookies.getCookieStore().getCookies().stream().filter(c -> c.getName().equals(name))
                .map(HttpCookie::getValue).findFirst().orElse(null);
    }

    @Test
    void theWholeLoginWithRealCookies() throws Exception {
        HttpResponse<String> home = send("GET", "/", "", null);
        assertThat(home.statusCode()).isEqualTo(302);
        assertThat(home.headers().firstValue("Location")).hasValue("/login.html");
        String firstCsrf = cookie("XSRF-TOKEN");
        assertThat(firstCsrf).isNotBlank();
        assertThat(cookie("CAREER_RADAR_SESSION")).as("no session before signing in").isNull();

        String credentials = PruebaApi.login("samuel", PruebaApi.CLAVE);
        HttpResponse<String> login = send("POST", "/api/auth/login", credentials, firstCsrf);
        assertThat(login.statusCode()).isEqualTo(200);
        List<String> set = login.headers().allValues("Set-Cookie");
        // No Secure: the browser would drop it over the plain http of the home network.
        assertThat(set).anySatisfy(c -> assertThat(c).startsWith("CAREER_RADAR_SESSION=").contains("HttpOnly", "SameSite=Lax", "Max-Age=2592000")
                .doesNotContain("Secure"));
        // The page's JavaScript has to read this one.
        assertThat(set).anySatisfy(c -> assertThat(c).startsWith("XSRF-TOKEN=").contains("SameSite=Lax").doesNotContain("HttpOnly"));
        assertThat(cookie("XSRF-TOKEN")).isNotEqualTo(firstCsrf);

        assertThat(send("GET", "/", "", null).body()).contains("Cola de revisión");
        String domain = "{\"dominio\": \"ejemplo-malo.com\"}";
        assertThat(send("POST", "/api/dominios-bloqueados", domain, null).statusCode()).isEqualTo(403);
        assertThat(send("POST", "/api/dominios-bloqueados", domain, "inventado").statusCode()).isEqualTo(403);
        assertThat(send("POST", "/api/dominios-bloqueados", domain, cookie("XSRF-TOKEN")).statusCode()).isEqualTo(201);

        assertThat(send("POST", "/api/auth/logout", "", cookie("XSRF-TOKEN")).statusCode()).isEqualTo(204);
        assertThat(cookie("CAREER_RADAR_SESSION")).isNull();
        assertThat(send("GET", "/api/ofertas/cola", "", null).statusCode()).isEqualTo(401);
    }

    @Test
    void sessionsLast30DaysWithoutActivity() {
        assertThat(servletContext.getSessionTimeout()).as("minutes").isEqualTo(30 * 24 * 60);
    }

    @Test
    void requestsWithATokenDoNotOpenASession() throws Exception {
        String token = HashToken.generar();
        new JdbcTemplate(dataSource).update("UPDATE usuarios SET hash_token_api = ?", HashToken.sha256Hex(token));
        HttpRequest.Builder r = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/dominios-bloqueados"))
                .header("Content-Type", "application/json").header("Authorization", "Bearer " + token);
        HttpResponse<String> read = browser.send(r.GET().build(), HttpResponse.BodyHandlers.ofString());
        HttpResponse<String> write = browser.send(r.POST(HttpRequest.BodyPublishers.ofString("{\"dominio\": \"malo.com\"}")).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(read.statusCode()).isEqualTo(200);
        assertThat(write.statusCode()).isEqualTo(201);
        assertThat(cookie("CAREER_RADAR_SESSION")).isNull();
    }
}
