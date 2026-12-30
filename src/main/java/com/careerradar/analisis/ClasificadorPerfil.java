package com.careerradar.analisis;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.careerradar.dominio.Perfil;

/**
 * Asigna DEV, IT, MOD_OPS, CALL_CENTER o BACK_OFFICE según palabras clave. Una coincidencia en el
 * título vale 3 puntos y en la descripción 1. Si no hay ninguna señal, no hay perfil
 * y la oferta se descarta.
 * <p>
 * Regla CALL_CENTER: si el anuncio pide atención telefónica (aunque sea mixta con IT u
 * otra cosa), la categoría es CALL_CENTER. Las menciones negadas no cuentan.
 */
public class ClasificadorPerfil {

    static final int PESO_TITULO = 3;
    static final int PESO_DESCRIPCION = 1;

    static final Map<Perfil, List<String>> FRASES_TITULO = Map.of(
            Perfil.DEV, List.of(
                    "desarrollador", "desarrolladora", "developer", "programador", "programadora", "programmer",
                    "software engineer", "ingeniero de software", "ingeniera de software", "backend", "back end",
                    "full stack", "fullstack", "java", "spring", "desenvolupador", "desenvolupadora",
                    "programadors", "enginyer de software", "enginyera de software", "practicas dam"),
            Perfil.IT, List.of(
                    "tecnico de sistemas", "tecnica de sistemas", "tecnico informatico", "tecnica informatica",
                    "tecnico it", "tecnica it", "it support", "soporte it", "soporte tecnico", "soporte informatico",
                    "helpdesk", "help desk", "service desk", "sysadmin", "administrador de sistemas",
                    "administradora de sistemas", "system administrator", "systems administrator", "qa", "tester",
                    "quality assurance", "test engineer", "tecnico de redes", "microinformatica", "devops",
                    "tecnic de sistemes", "tecnica de sistemes", "tecnic informatic", "tecnica informatica",
                    "tecnic it", "suport it", "suport tecnic", "suport informatic", "administrador de sistemes",
                    "administradora de sistemes", "tecnic de xarxes", "informatic",
                    "technical support", "soporte de aplicaciones", "soporte aplicaciones", "application support"),
            // MOD_OPS is OSINT / fraud / trust & safety investigations since 2026-12-19.
            // Content moderation moved to BACK_OFFICE (Samuel's decision).
            Perfil.MOD_OPS, List.of(
                    "osint", "trust and safety", "trust safety", "fraud analyst", "analista de fraude",
                    "fraud specialist", "especialista en fraude", "safety analyst", "integrity analyst",
                    "threat intelligence", "intelligence analyst", "analista de inteligencia", "analista de frau",
                    // Identity checks against fraud (2026-12-29).
                    "kyc analyst", "analista kyc", "analista de kyc", "kyc specialist", "kycb analyst", "kyb analyst",
                    "kyb specialist", "kyc quality", "aml analyst", "analista aml", "analista de aml", "aml specialist"),
            Perfil.CALL_CENTER, List.of(
                    "teleoperador", "teleoperadora", "call center", "callcenter", "contact center",
                    "atencion telefonica", "soporte telefonico", "atencion al cliente", "customer service",
                    "phone support", "customer support agent", "agente de atencion al cliente",
                    "atencio telefonica", "atencio al client", "teleoperadors"),
            Perfil.BACK_OFFICE, List.of(
                    "back office", "backoffice", "administrativo", "administrativa", "auxiliar administrativo",
                    "auxiliar administrativa", "data entry", "entrada de datos", "grabador de datos",
                    "grabadora de datos", "gestor de datos", "gestora de datos", "administrative assistant",
                    "office assistant", "administratiu", "auxiliar administratiu",
                    // Content moderation belongs here since 2026-12-19.
                    "moderador", "moderadora", "moderator", "moderacion", "content moderation", "moderacio",
                    "analista de continguts", "analista de contenido", "content analyst", "content reviewer",
                    "revisor de contenido", "revisora de contenido", "community operations",
                    // Titles from the back office CV and jobs that fit it (2026-12-19).
                    "gestion de datos", "gestor de datos", "data management", "data specialist", "calidad de datos",
                    "data quality", "data annotator", "data labeler", "data labeling", "anotador de datos",
                    "anotadora de datos", "etiquetador de datos", "etiquetadora de datos", "verificador de datos",
                    "verificadora de datos", "tramitador", "tramitadora", "gestor de casos", "gestora de casos",
                    "case handler", "operations assistant", "gestio de dades",
                    "content quality", "content operations"),
            // EXPLORAR has no keywords: only Samuel's sheet puts an offer there.
            Perfil.EXPLORAR, List.of());

    /** Atención telefónica / soporte por voz: si aparece (no negada), la categoría es CALL_CENTER. */
    static final List<String> FRASES_VOZ = List.of(
            "atencion telefonica", "atencion al cliente telefonica", "atencion al cliente por telefono",
            "soporte telefonico", "asistencia telefonica", "servicio telefonico",
            "call center", "callcenter", "contact center", "teleoperador", "teleoperadora", "teleoperadores",
            "llamadas entrantes", "llamadas salientes", "gestion de llamadas", "atender llamadas", "recepcion de llamadas",
            "phone support", "telephone support", "support by phone", "voice support", "voice process",
            "atencio telefonica", "trucades entrants", "trucades sortints", "gestio de trucades", "atendre trucades",
            "inbound calls", "outbound calls", "answering calls", "handling calls", "handle calls", "take calls");

    static final Map<Perfil, List<String>> FRASES_DESCRIPCION = Map.of(
            Perfil.DEV, List.of(
                    "java", "spring", "spring boot", "api rest", "apis rest", "rest api", "microservicios",
                    "microservices", "maven", "hibernate", "jpa", "desarrollo de software", "software development",
                    "programacion", "backend", "back end", "desenvolupament de software", "programacio"),
            Perfil.IT, List.of(
                    "sistemas", "redes", "active directory", "windows server", "incidencias", "ticketing",
                    "soporte a usuarios", "user support", "casos de prueba", "test cases", "pruebas manuales",
                    "manual testing", "administracion de sistemas", "infraestructura", "infrastructure",
                    "sistemes", "xarxes", "incidencies", "suport a usuaris", "administracio de sistemes", "proves manuals"),
            Perfil.MOD_OPS, List.of(
                    "osint", "open source intelligence", "fuentes abiertas", "investigacion", "investigations",
                    "abuse", "fraude", "fraud", "trust and safety", "threat intelligence"),
            Perfil.CALL_CENTER, FRASES_VOZ,
            Perfil.BACK_OFFICE, List.of(
                    "back office", "backoffice", "tareas administrativas", "gestion administrativa",
                    "introduccion de datos", "grabacion de datos", "entrada de datos", "data entry",
                    "gestion documental", "facturacion", "control de calidad de datos", "administrative tasks",
                    "tasques administratives", "gestio administrativa",
                    "moderacion", "moderation", "politicas de contenido", "content policies", "content policy",
                    "community guidelines", "normas de la comunidad", "contenido danino", "harmful content",
                    "gestion de datos", "data management", "calidad de datos", "data quality", "etiquetado de datos",
                    "anotacion de datos", "data labeling", "data annotation", "verificacion de datos",
                    "gestion de expedientes", "tramitacion", "alto volumen de casos"),
            Perfil.EXPLORAR, List.of());

    /** Puntos por perfil y frases que coincidieron, para explicar la decisión. */
    public record Resultado(Optional<Perfil> perfil, Map<Perfil, Integer> puntos, Map<Perfil, List<String>> coincidencias) {

        /** ¿El perfil elegido aparece en el título (señal fuerte)? */
        public boolean enTitulo() {
            return perfil.map(p -> coincidencias.get(p).stream().anyMatch(c -> c.startsWith("titulo:"))).orElse(false);
        }

        /** Same signals, but with the category given by whoever sent the offer (Samuel's sheet). */
        public Resultado withCategory(Perfil category) {
            return new Resultado(Optional.of(category), puntos, coincidencias);
        }
    }

    public Resultado clasificar(OfertaEntrada oferta) {
        String titulo = Texto.palabras(oferta.titulo());
        String descripcion = Texto.palabras(oferta.descripcion());

        Map<Perfil, Integer> puntos = new EnumMap<>(Perfil.class);
        Map<Perfil, List<String>> coincidencias = new EnumMap<>(Perfil.class);
        for (Perfil p : Perfil.values()) {
            int total = 0;
            List<String> encontradas = new ArrayList<>();
            // En CALL_CENTER importa la negación ("sin atención telefónica").
            boolean conNegacion = p == Perfil.CALL_CENTER;
            for (String f : FRASES_TITULO.get(p)) {
                if (conNegacion ? Texto.contieneAfirmativo(titulo, f) : Texto.contiene(titulo, f)) {
                    total += PESO_TITULO;
                    encontradas.add("titulo:" + f);
                }
            }
            for (String f : FRASES_DESCRIPCION.get(p)) {
                if (conNegacion ? Texto.contieneAfirmativo(descripcion, f) : Texto.contiene(descripcion, f)) {
                    total += PESO_DESCRIPCION;
                    encontradas.add("descripcion:" + f);
                }
            }
            puntos.put(p, total);
            coincidencias.put(p, List.copyOf(encontradas));
        }

        // Atención telefónica (aunque sea mixta) => CALL_CENTER.
        String todo = Texto.palabras(oferta.textoCompleto());
        if (FRASES_VOZ.stream().anyMatch(f -> Texto.contieneAfirmativo(todo, f))) {
            return new Resultado(Optional.of(Perfil.CALL_CENTER), Map.copyOf(puntos), Map.copyOf(coincidencias));
        }

        // Máximo; en empate gana el orden DEV > IT > MOD_OPS > CALL_CENTER > BACK_OFFICE (orden del enum).
        Perfil mejor = null;
        for (Perfil p : Perfil.values()) {
            if (puntos.get(p) > 0 && (mejor == null || puntos.get(p) > puntos.get(mejor))) {
                mejor = p;
            }
        }
        return new Resultado(Optional.ofNullable(mejor), Map.copyOf(puntos), Map.copyOf(coincidencias));
    }
}
