package com.careerradar.api;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/** A local stand-in for Adzuna, Jooble, Get on Board, InfoJobs, Greenhouse, Lever, Ashby and Feina Activa, so tests never reach the internet. */
final class FakeJobApis {

    static final FakeJobApis INSTANCE = new FakeJobApis();

    final HttpServer server;
    final List<String> requests = new CopyOnWriteArrayList<>();

    private FakeJobApis() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        server.createContext("/", this::handle);
        server.start();
    }

    String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private void handle(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        String query = ex.getRequestURI().getRawQuery() == null ? "" : ex.getRequestURI().getRawQuery();
        String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        requests.add(ex.getRequestMethod() + " " + path + "?" + query + " " + body + " UA=" + ex.getRequestHeaders().getFirst("User-Agent"));
        String json;
        int status = 200;
        if (path.equals("/v1/boards/acme/jobs")) {
            json = GREENHOUSE;
        } else if (path.equals("/v1/boards/ratelimited/jobs")) {
            status = 429;
            json = "{}";
        } else if (path.equals("/api/v0/search/jobs") && query.contains("query=qa") && query.contains("page=1")
                && query.contains("expand=")) {
            json = GETONBOARD;
        } else if (path.equals("/api/9/offer")) {
            // Basic base64("ij-id:ij-secret")
            if (!"Basic aWotaWQ6aWotc2VjcmV0".equals(ex.getRequestHeaders().getFirst("Authorization"))) {
                status = 401;
                json = "{\"error\":\"102\",\"error_description\":\"Client credentials not valid\"}";
            } else {
                json = query.contains("q=java+junior") && query.contains("province=barcelona") && query.contains("page=1")
                        ? INFOJOBS : "{\"offers\": [], \"totalPages\": 0}";
            }
        } else if (path.equals("/api/offers/offers-xml")) {
            json = FEINA_ACTIVA;                                   // XML, served the same way
        } else if (path.equals("/posting-api/job-board/acmebcn") && query.contains("includeCompensation=true")) {
            json = ASHBY;
        } else if (path.equals("/v0/postings/lodgify")) {
            json = LEVER;
        } else if (path.equals("/v1/api/jobs/es/search/1") && query.contains("app_id=test-id")) {
            json = ADZUNA;
        } else if (path.equals("/api/test-jooble-key")) {
            json = body.contains("\"page\":\"1\"") ? JOOBLE : "{\"totalCount\":2,\"jobs\":[]}";
        } else {
            status = 404;
            json = "{}";
        }
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static final String GREENHOUSE = """
            {"jobs": [
              {"id": 1, "title": "Junior Backend Developer (Java)", "company_name": "Acme",
               "absolute_url": "https://boards.greenhouse.io/acme/jobs/1",
               "location": {"name": "Barcelona, Spain"}, "first_published": "2026-12-10T09:00:00Z",
               "content": "&lt;p&gt;Junior role, 0-2 years. Java, Spring Boot, PostgreSQL, Docker and Git.&lt;/p&gt;&lt;p&gt;Permanent contract, full-time, 40 hours per week. Hybrid in Barcelona.&lt;/p&gt;"},
              {"id": 2, "title": "Senior Backend Engineer", "company_name": "Acme",
               "absolute_url": "https://boards.greenhouse.io/acme/jobs/2",
               "location": {"name": "New York, NY"}, "content": "&lt;p&gt;Java&lt;/p&gt;"}
            ]}
            """;

    private static final String GETONBOARD = """
            {"data": [
              {"id": "qa-junior-acme-remote", "type": "job",
               "links": {"public_url": "https://www.getonbrd.com/jobs/qa-junior-acme-remote"},
               "attributes": {"title": "QA Tester", "remote": true, "remote_modality": "fully_remote", "countries": ["Remote"],
                 "published_at": 1765360800, "seniority": {"data": {"id": 2, "type": "seniority"}},
                 "min_salary": 1500, "max_salary": 1800,
                 "description": "<p>Pruebas manuales y casos de prueba con Jira y Selenium.</p>",
                 "functions": "<ul><li>Testing de regresión</li></ul>", "desirable": null, "benefits": null,
                 "company": {"data": {"id": "acme", "type": "company", "attributes": {"name": "Acme QA"}}}}},
              {"id": "qa-santiago", "type": "job",
               "links": {"public_url": "https://www.getonbrd.com/jobs/qa-santiago"},
               "attributes": {"title": "QA Analyst", "remote": false, "countries": ["Chile"],
                 "seniority": {"data": {"id": 3, "type": "seniority"}}, "description": "<p>Presencial en Santiago.</p>",
                 "company": {"data": {"id": "b", "type": "company", "attributes": {"name": "Beta"}}}}}
            ],
             "meta": {"page": 1, "per_page": 50, "total_pages": 1}}
            """;

    private static final String INFOJOBS = """
            {"totalResults": 2, "currentPage": 1, "totalPages": 1, "pageSize": 50,
             "offers": [
              {"id": "abc123", "title": "Programador/a Java Junior",
               "link": "https://www.infojobs.net/barcelona/programador-java-junior/of-iabc123",
               "city": "Barcelona", "province": {"id": 9, "value": "Barcelona"},
               "author": {"id": "1", "name": "Acme Software SL"},
               "published": "2025-12-12T09:30:00.000Z",
               "requirementMin": "Java, Spring Boot, SQL y Git. Ganas de aprender.",
               "experienceMin": {"id": 1, "value": "No Requerida"},
               "contractType": {"id": 1, "value": "Indefinido"},
               "workDay": {"id": 1, "value": "Completa"},
               "teleworking": {"id": 3, "value": "Híbrido"},
               "study": {"id": 1, "value": "Ciclo Formativo Grado Superior"},
               "salaryMin": {"id": 10, "value": "22.000 €"}, "salaryMax": {"id": 11, "value": "24.000 €"},
               "salaryPeriod": {"id": 3, "value": "Bruto/año"}, "salaryDescription": ""},
              {"id": "noco", "title": "Oferta sin empresa", "link": "https://www.infojobs.net/x/of-inoco",
               "author": {}, "province": {"id": 9, "value": "Barcelona"}}
             ]}
            """;

    private static final String FEINA_ACTIVA = """
            <ofertes><feinaactiva>
            <ad><id>FA1</id><url>https://feinaactiva.gencat.cat/search/offers/detail/FA1</url>
              <title>TÈCNIC/A INFORMÀTIC/A JUNIOR</title>
              <content>Suport a usuaris, manteniment d&apos;equips, Linux, Windows i xarxes. Ticketing amb GLPI.</content>
              <company>Empresa Sector Informàtica</company><experience>Sense experiència</experience>
              <requirements>català, espanyol</requirements><studies></studies><category/>
              <contract>Contracte laboral indefinit</contract><workingHours>Jornada completa</workingHours>
              <date>10/12/2026</date><salaryMin>1800</salaryMin><salaryMax>2000</salaryMax>
              <city>BARCELONA</city><region>BARCELONA</region><status>PUBLISHED</status><origin>FA</origin></ad>
            <ad><id>FA2</id><url>https://feinaactiva.gencat.cat/search/offers/detail/FA2</url>
              <title>TÉCNICO/A INFORMÁTICO/A</title><content>Soporte informático.</content><company>Otra SL</company>
              <contract>Contracte laboral temporal (6 mesos)</contract><workingHours>Jornada parcial (20 hores - jornada setmanal)</workingHours>
              <date>11/12/2026</date><city>SABADELL</city><region>BARCELONA</region><status>PUBLISHED</status></ad>
            <ad><id>FA3</id><url>https://feinaactiva.gencat.cat/search/offers/detail/FA3</url>
              <title>AUXILIAR ADMINISTRATIU/IVA</title><content>Coneixements d&apos;informàtica a nivell usuari.</content>
              <company>Gestoria</company><contract>Contracte laboral indefinit</contract><workingHours>Jornada completa</workingHours>
              <date>12/12/2026</date><city>BARCELONA</city><region>BARCELONA</region><status>PUBLISHED</status></ad>
            </feinaactiva><sicas>
            <ad><id>S1</id><url>https://feinaactiva.gencat.cat/search/offers/detail/S1</url>
              <title>INFORMÀTIC/A DE SISTEMES</title><content>Administració de sistemes Linux.</content>
              <contract>Contracte laboral temporal</contract><workingHours>Jornada completa</workingHours>
              <date>13/12/2026</date><city>BARCELONA</city><region>BARCELONA</region><status>PUBLISHED</status></ad>
            </sicas></ofertes>
            """;

    private static final String ASHBY = """
            {"apiVersion": "1", "jobs": [
              {"id": "1", "title": "Junior Backend Developer (Java)", "isListed": true,
               "location": "Barcelona", "secondaryLocations": [{"location": "Madrid"}], "workplaceType": "Hybrid",
               "employmentType": "FullTime", "publishedAt": "2025-12-11T10:00:00.000+00:00",
               "jobUrl": "https://jobs.ashbyhq.com/acmebcn/1", "applyUrl": "https://jobs.ashbyhq.com/acmebcn/1/application",
               "descriptionPlain": "Java, Spring Boot, PostgreSQL, Docker y Git. Contrato indefinido.",
               "shouldDisplayCompensationOnJobPostings": true,
               "compensation": {"compensationTierSummary": "€26K – €30K"}},
              {"id": "2", "title": "Hidden role", "isListed": false, "location": "Barcelona",
               "jobUrl": "https://jobs.ashbyhq.com/acmebcn/2", "descriptionPlain": "Not public"},
              {"id": "3", "title": "Account Executive", "isListed": true, "location": "New York",
               "workplaceType": "OnSite", "jobUrl": "https://jobs.ashbyhq.com/acmebcn/3", "descriptionPlain": "Sales"},
              {"id": "4", "title": "Java Developer", "isListed": true, "location": "Remote - Spain", "isRemote": true,
               "jobUrl": "https://jobs.ashbyhq.com/acmebcn/4", "descriptionPlain": "Java",
               "shouldDisplayCompensationOnJobPostings": false,
               "compensation": {"compensationTierSummary": "€90K – €120K"}}
            ]}
            """;

    private static final String LEVER = """
            [
              {"text": "IT Support Technician", "hostedUrl": "https://jobs.lever.co/lodgify/a",
               "applyUrl": "https://jobs.lever.co/lodgify/a/apply", "createdAt": 1765360800000,
               "categories": {"location": "Barcelona"}, "workplaceType": "hybrid",
               "descriptionPlain": "Junior IT support: Linux, Active Directory, helpdesk.",
               "lists": [{"text": "Requirements", "content": "<li>English</li><li>Docker basics</li>"}]},
              {"text": "Sales Lead", "hostedUrl": "https://jobs.lever.co/lodgify/b",
               "categories": {"location": "Lisbon"}, "workplaceType": "onsite", "descriptionPlain": "Sales."}
            ]
            """;

    private static final String ADZUNA = """
            {"count": 1, "results": [
              {"title": "Desarrollador <strong>Java</strong> Junior", "redirect_url": "https://www.adzuna.es/land/ad/111",
               "description": "Buscamos desarrollador Java junior en Barcelona, presencial. Java, SQL y Git...",
               "company": {"display_name": "Beta Software"}, "location": {"display_name": "Barcelona, Cataluña"},
               "created": "2026-12-12T08:00:00Z", "salary_min": 30000, "salary_max": 30000, "salary_is_predicted": "1"}
            ]}
            """;

    private static final String JOOBLE = """
            {"totalCount": 2, "jobs": [
              {"title": "Moderador/a de contenido", "location": "Barcelona", "company": "Gamma Services",
               "snippet": "Moderación de contenido según políticas de contenido. Excel. Jornada completa.",
               "source": "gamma.es", "link": "https://jooble.org/desc/222", "updated": "2026-12-11T10:00:00"},
              {"title": "Desarrollador Java", "location": "Barcelona", "company": "Spam SL",
               "snippet": "Java", "source": "es.jobleads.com", "link": "https://jooble.org/desc/333"}
            ]}
            """;
}
