package com.careerradar.analisis;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Catálogo de tecnologías reconocibles: nombre canónico → formas de escribirlo (normalizadas). */
final class Tecnologias {

    private Tecnologias() {
    }

    static final Map<String, List<String>> CATALOGO = new LinkedHashMap<>();

    static {
        CATALOGO.put("Java", List.of("java"));
        CATALOGO.put("Spring Boot", List.of("spring boot", "springboot", "spring"));
        CATALOGO.put("Maven", List.of("maven"));
        CATALOGO.put("Hibernate/JPA", List.of("hibernate", "jpa"));
        CATALOGO.put("SQL", List.of("sql"));
        CATALOGO.put("PostgreSQL", List.of("postgresql", "postgres"));
        CATALOGO.put("MySQL", List.of("mysql", "mariadb"));
        CATALOGO.put("Oracle DB", List.of("oracle"));
        CATALOGO.put("MongoDB", List.of("mongodb", "mongo"));
        CATALOGO.put("Linux", List.of("linux", "ubuntu", "debian", "red hat", "redhat", "centos"));
        CATALOGO.put("Docker", List.of("docker"));
        CATALOGO.put("Kubernetes", List.of("kubernetes", "k8s"));
        CATALOGO.put("Git", List.of("git", "github", "gitlab"));
        CATALOGO.put("Python", List.of("python"));
        CATALOGO.put("JavaScript", List.of("javascript", "js"));
        CATALOGO.put("TypeScript", List.of("typescript"));
        CATALOGO.put("React", List.of("react", "reactjs"));
        CATALOGO.put("Angular", List.of("angular"));
        CATALOGO.put("Node.js", List.of("node", "nodejs", "node js"));
        CATALOGO.put("PHP", List.of("php"));
        CATALOGO.put("C#/.NET", List.of("c#", "net core", "dotnet"));
        CATALOGO.put("HTML/CSS", List.of("html", "css"));
        CATALOGO.put("AWS", List.of("aws", "amazon web services"));
        CATALOGO.put("Azure", List.of("azure"));
        CATALOGO.put("Windows Server", List.of("windows server"));
        CATALOGO.put("Active Directory", List.of("active directory"));
        CATALOGO.put("Redes", List.of("tcp ip", "dns", "dhcp", "vpn"));
        CATALOGO.put("Jira", List.of("jira"));
        CATALOGO.put("Selenium", List.of("selenium"));
        CATALOGO.put("Excel", List.of("excel"));
        CATALOGO.put("Google Sheets", List.of("google sheets"));
        CATALOGO.put("OSINT", List.of("osint", "open source intelligence"));
    }

    /** The catalogue name of a technology written in any of its forms: "postgres" -> "PostgreSQL". */
    static Optional<String> canonico(String escrito) {
        String buscado = Texto.palabras(escrito).strip();
        return CATALOGO.entrySet().stream()
                .filter(e -> e.getValue().contains(buscado) || Texto.palabras(e.getKey()).strip().equals(buscado))
                .map(Map.Entry::getKey).findFirst();
    }

    static List<String> detectar(String palabras) {
        List<String> encontradas = new ArrayList<>();
        CATALOGO.forEach((nombre, formas) -> {
            if (formas.stream().anyMatch(f -> Texto.contiene(palabras, f))) {
                encontradas.add(nombre);
            }
        });
        return List.copyOf(encontradas);
    }
}
