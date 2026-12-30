package com.careerradar.demo;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.springframework.boot.SpringApplication;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import com.careerradar.CareerRadarApplication;
import com.careerradar.auth.HashToken;
import com.careerradar.auth.Usuario;
import com.careerradar.auth.UsuarioRepositorio;
import com.careerradar.auth.UsuarioServicio;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;

/**
 * Local preview of the dashboard with FAKE demo data. Test code only: it never touches
 * homelab-postgres. Starts a temporary PostgreSQL, applies db/schema.sql, runs the app on
 * 127.0.0.1:8096 and loads a few invented offers through the public API.
 * The demo CV PDFs are placeholders that say "DEMO", not real CVs.
 */
public final class DemoServer {

    private DemoServer() {
    }

    public static void main(String[] args) throws Exception {
        EmbeddedPostgres pg = EmbeddedPostgres.builder().start();
        String url = "jdbc:postgresql://localhost:" + pg.getPort() + "/postgres";
        new JdbcTemplate(new DriverManagerDataSource(url, "postgres", "postgres"))
                .execute(Files.readString(Path.of("db/schema.sql")));

        Path cvs = Path.of("target/demo-cvs");
        Files.createDirectories(cvs.resolve(DEMO_USER));
        for (String file : List.of("CV_Dev_ES.pdf", "CV_Dev_EN.pdf", "CV_IT_ES.pdf", "CV_IT_EN.pdf")) {
            Files.write(cvs.resolve(DEMO_USER).resolve(file), placeholderPdf("DEMO - " + file + " - no es un CV real"));
        }

        int port = Integer.parseInt(System.getenv().getOrDefault("DEMO_PORT", "8096"));
        // DEMO_HOST lets the preview listen on another private address.
        String host = System.getenv().getOrDefault("DEMO_HOST", "127.0.0.1");
        ApplicationContext app = SpringApplication.run(CareerRadarApplication.class,
                "--spring.datasource.url=" + url,
                "--spring.datasource.username=postgres",
                "--spring.datasource.password=postgres",
                "--server.address=" + host,
                "--server.port=" + port,
                "--career-radar.cvs.dir=" + cvs);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                pg.close();
            } catch (Exception ignored) {
                // shutting down
            }
        }));
        token = createDemoUser(app);
        seed("http://" + host + ":" + port);
        System.out.println("\n>>> Demo dashboard: http://" + host + ":" + port + "/  (Ctrl+C to stop)");
        System.out.println(">>> User: " + DEMO_USER + "  Password: " + DEMO_PASSWORD
                + "  (only exists in this temporary demo database)\n");
    }

    private static final String DEMO_USER = "demo";
    private static final String DEMO_PASSWORD = "demo-local-1234";
    /** API token of the demo user, for the calls that load the demo data. */
    private static String token;

    private static String createDemoUser(ApplicationContext app) {
        Usuario demo = app.getBean(UsuarioServicio.class).crear(DEMO_USER, "Demo", DEMO_PASSWORD, true);
        String newToken = HashToken.generar();
        app.getBean(UsuarioRepositorio.class).guardarHashToken(demo.id(), HashToken.sha256Hex(newToken));
        return newToken;
    }

    private static final HttpClient HTTP = HttpClient.newHttpClient();

    private static String call(String method, String url, String json) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + token)
                .method(method, HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .build();
        return HTTP.send(request, HttpResponse.BodyHandlers.ofString()).body();
    }

    private static long offer(String base, String url, String company, String title, String description, String location,
            String channel) throws Exception {
        String body = """
                {"url": "%s", "portalOrigen": "%s", "empresa": "%s", "titulo": "%s", "descripcion": "%s",
                 "ubicacion": "%s", "canalEnvio": "%s", "urlAplicacion": "%s/apply"}
                """.formatted(url, url.contains("linkedin") ? "LinkedIn" : "InfoJobs", company, title, description,
                location, channel, url);
        String response = call("POST", base + "/api/ofertas", body);
        return response.contains("\"id\":") ? Long.parseLong(response.replaceAll(".*\"id\":(\\d+).*", "$1")) : -1;
    }

    private static void move(String base, long id, String... states) throws Exception {
        for (String state : states) {
            call("PATCH", base + "/api/ofertas/" + id + "/estado", "{\"estado\": \"" + state + "\"}");
        }
    }

    private static void seed(String base) throws Exception {
        long a = offer(base, "https://www.infojobs.net/demo/1", "Demo Software SL", "Desarrollador/a Backend Java Junior",
                "Buscamos un desarrollador junior en Barcelona (modelo híbrido). Java, Spring Boot, PostgreSQL, Docker, Git y Maven. "
                        + "Contrato indefinido, jornada completa de 40 horas semanales, salario 24.000 - 28.000 € brutos anuales.",
                "Barcelona", "PORTAL_INTERNO");
        long b = offer(base, "https://www.linkedin.com/jobs/view/demo-2", "Ejemplo Tech", "Junior Java Developer",
                "We are looking for a junior developer to join our team. Fully remote within Spain. Java, SQL, Linux and Git. "
                        + "Permanent contract, full-time, 37.5 hours per week, 22k - 25k € gross per year.",
                "España", "ATS_EXTERNO");
        long c = offer(base, "https://www.infojobs.net/demo/3", "Sistemas Demo", "Técnico/a de Sistemas Junior",
                "Administración de sistemas Linux y redes, Active Directory y Docker. Barcelona, presencial. "
                        + "Contrato temporal de 6 meses, 1.500 € brutos al mes.",
                "Barcelona", "FORMULARIO_WEB");
        long d = offer(base, "https://www.infojobs.net/demo/4", "Comercial Demo", "Desarrollador Java Junior",
                "Java y SQL en Barcelona. Parte del puesto incluye televenta a clientes.", "Barcelona", "PORTAL_INTERNO");
        offer(base, "https://www.linkedin.com/jobs/view/demo-5", "Global Demo Inc", "Senior Java Engineer",
                "We are looking for a senior engineer with 6+ years of experience. Java, Kubernetes, AWS. Office in Madrid.",
                "Madrid", "ATS_EXTERNO");
        long f = offer(base, "https://www.infojobs.net/demo/6", "QA Demo", "QA Tester Junior",
                "Casos de prueba y pruebas manuales, Jira y Selenium. 100% remoto. Jornada completa.", "", "EMAIL_DIRECTO");
        long g = offer(base, "https://www.infojobs.net/demo/7", "Moderación Demo", "Moderador/a de contenido",
                "Revisión de contenido según políticas de contenido, OSINT básico y Excel. Barcelona híbrido. Turnos rotativos.",
                "Barcelona", "PORTAL_INTERNO");
        offer(base, "https://www.infojobs.net/demo/8", "Datos Demo", "Desarrollador Python",
                "Python, React y AWS. Remote from Germany or anywhere in the EU.", "Berlin", "ATS_EXTERNO");

        move(base, a, "APLICADA", "ENTREVISTA");
        move(base, b, "APLICADA", "PRUEBA_TECNICA", "OFERTA");
        move(base, c, "APLICADA");
        move(base, f, "APLICADA", "DESCARTADA");
        move(base, g, "DESCARTADA");
        if (d < 0) {
            System.out.println("cold-sales demo offer was not created");
        }

        call("POST", base + "/api/cuentas-portales", """
                {"portal": "InfoJobs", "usuarioEmail": "demo@example.com", "metodoAcceso": "PASSWORD",
                 "urlLogin": "https://www.infojobs.net/", "referenciaGestorClaves": "Bitwarden - InfoJobs"}
                """);
        call("POST", base + "/api/cuentas-portales", """
                {"portal": "LinkedIn", "usuarioEmail": "demo@example.com", "metodoAcceso": "GOOGLE_OAUTH",
                 "urlLogin": "https://www.linkedin.com/login", "referenciaGestorClaves": "Google", "notas": "Entrar con Google"}
                """);
    }

    /** A tiny valid one-page PDF with a single line of text. */
    static byte[] placeholderPdf(String text) {
        String stream = "BT /F1 18 Tf 60 760 Td (" + text.replace("(", "").replace(")", "") + ") Tj ET";
        String[] objects = {
            "<< /Type /Catalog /Pages 2 0 R >>",
            "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
            "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>",
            "<< /Length " + stream.length() + " >>\nstream\n" + stream + "\nendstream",
            "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
        };
        StringBuilder pdf = new StringBuilder("%PDF-1.4\n");
        int[] offsets = new int[objects.length];
        for (int i = 0; i < objects.length; i++) {
            offsets[i] = pdf.length();
            pdf.append(i + 1).append(" 0 obj\n").append(objects[i]).append("\nendobj\n");
        }
        int xref = pdf.length();
        pdf.append("xref\n0 ").append(objects.length + 1).append("\n0000000000 65535 f \n");
        for (int offset : offsets) {
            pdf.append(String.format("%010d 00000 n \n", offset));
        }
        pdf.append("trailer\n<< /Size ").append(objects.length + 1).append(" /Root 1 0 R >>\nstartxref\n").append(xref).append("\n%%EOF\n");
        return pdf.toString().getBytes(StandardCharsets.US_ASCII);
    }
}
