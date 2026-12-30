package com.careerradar.analisis;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import com.careerradar.dominio.Idioma;
import com.careerradar.dominio.Modalidad;
import com.careerradar.dominio.Nivel;
import com.careerradar.dominio.PeriodoSalario;
import com.careerradar.dominio.Perfil;
import com.careerradar.dominio.ProbabilidadLlamada;

/**
 * Fórmula de compatibilidad de CLAUDE.md, sección 4 (100 puntos):
 * rol 30 · tecnologías 25 · nivel 15 · contrato/jornada/salario 15 · ubicación/idioma 15.
 * Los datos que la oferta no da reciben una puntuación neutra baja, nunca la máxima.
 */
public class CalculadoraCompatibilidad {

    public static final int UMBRAL_REVISION = 90;

    public DesgloseScore calcular(PerfilCandidato candidato, Perfil perfil, Idioma idioma,
            ClasificadorPerfil.Resultado clasificacion, Condiciones c) {
        List<DesgloseScore.Componente> componentes = List.of(
                rol(perfil, clasificacion),
                tecnologias(candidato, perfil, c),
                nivel(candidato, c),
                condiciones(candidato, c),
                ubicacion(candidato, idioma, c));
        int total = componentes.stream().mapToInt(DesgloseScore.Componente::puntos).sum();
        return new DesgloseScore(componentes, Math.max(0, Math.min(100, total)), UMBRAL_REVISION);
    }

    /** Heurística: ALTA con 80+, MEDIA con 60-79, BAJA por debajo. */
    public ProbabilidadLlamada probabilidad(int score) {
        if (score >= 80) {
            return ProbabilidadLlamada.ALTA;
        }
        return score >= 60 ? ProbabilidadLlamada.MEDIA : ProbabilidadLlamada.BAJA;
    }

    // ------------------------------------------------------------ rol (30)

    private DesgloseScore.Componente rol(Perfil perfil, ClasificadorPerfil.Resultado r) {
        int puntosPerfil = r.puntos().get(perfil);
        List<String> motivos = new ArrayList<>();
        int puntos;
        if (puntosPerfil == 0) {
            // Only possible when Samuel's sheet chose the category (no keyword of it in the offer).
            puntos = 15;
            motivos.add("Categoría " + perfil + " indicada en tu hoja; el anuncio no tiene sus palabras clave: puntuación neutra");
        } else if (r.enTitulo()) {
            puntos = 30;
            motivos.add("El título encaja con el perfil " + perfil);
        } else if (puntosPerfil >= 3) {
            puntos = 20;
            motivos.add("La descripción encaja con " + perfil + " (" + puntosPerfil + " señales), el título no");
        } else {
            puntos = 10;
            motivos.add("Encaje débil con " + perfil + " (" + puntosPerfil + " señal/es en la descripción)");
        }
        motivos.add("Coincidencias: " + String.join(", ", r.coincidencias().get(perfil)));
        return new DesgloseScore.Componente("rol", puntos, 30, motivos);
    }

    // ---------------------------------------------------- tecnologías (25)

    private DesgloseScore.Componente tecnologias(PerfilCandidato candidato, Perfil perfil, Condiciones c) {
        // One of the user's own skills that does not count in this category is not something they lack either.
        List<String> propias = candidato.propias(perfil);
        List<String> pedidas = c.tecnologias().stream()
                .filter(t -> Tecnologias.CATALOGO.containsKey(t) || propias.contains(t)).toList();
        if (pedidas.isEmpty()) {
            return new DesgloseScore.Componente("tecnologias", 10, 25,
                    List.of("La oferta no menciona tecnologías reconocibles: puntuación neutra"));
        }
        if (candidato.habilidades().isEmpty()) {
            return new DesgloseScore.Componente("tecnologias", 10, 25,
                    List.of("Tu perfil no tiene habilidades todavía: puntuación neutra", "Piden: " + String.join(", ", pedidas)));
        }
        List<String> dominadas = pedidas.stream().filter(t -> candidato.domina(perfil, t)).toList();
        List<String> faltan = pedidas.stream().filter(t -> !dominadas.contains(t)).toList();
        // Con 4 coincidencias ya es encaje completo aunque pidan muchas más.
        long halladas = pedidas.stream().filter(propias::contains).count();
        int delCatalogo = pedidas.size() - (int) halladas;
        int base = Math.min(delCatalogo, 4);
        int puntos = base == 0 ? 0 : (int) Math.round(25.0 * Math.min(dominadas.size() - halladas, base) / base);
        // Nobody can list what an offer asks for outside the catalogue, so the user's own skills only add:
        // from the neutral 10 up to 25 with 3 of them (or all, if they have fewer).
        if (halladas > 0) {
            int completo = Math.min(propias.size(), 3);
            puntos = Math.max(puntos, 10 + (int) Math.round(15.0 * Math.min(halladas, completo) / completo));
        }
        List<String> motivos = new ArrayList<>();
        motivos.add("Coinciden " + dominadas.size() + " de " + pedidas.size() + ": " + String.join(", ", dominadas));
        if (halladas > 0) {
            motivos.add("El anuncio nombra " + halladas + " de tus habilidades propias (con " + Math.min(propias.size(), 3) + " ya es el máximo)");
        }
        if (!faltan.isEmpty()) {
            motivos.add("No están en tu stack: " + String.join(", ", faltan));
        }
        return new DesgloseScore.Componente("tecnologias", puntos, 25, motivos);
    }

    // --------------------------------------------------------- nivel (15)

    /**
     * Compares the experience asked for with the years that suit the user (n):
     * up to n fits, up to n + 2 is a stretch. MID needs n of 3 or more and SENIOR of 5 or more.
     */
    private DesgloseScore.Componente nivel(PerfilCandidato candidato, Condiciones c) {
        if (candidato.anosExperiencia() == null) {
            return new DesgloseScore.Componente("nivel", 8, 15, List.of("Tu perfil no dice tu experiencia: puntuación neutra"));
        }
        int suyos = candidato.anosExperiencia();
        Integer anos = c.anosExperienciaMin();
        String anosTxt = anos == null ? "años no indicados" : anos + " año/s pedidos";
        int segunAnos = anos == null || anos <= suyos ? 15 : anos <= suyos + 2 ? 3 : 0;
        int puntos;
        String motivo;
        switch (c.nivel()) {
            case JUNIOR, ENTRY_LEVEL -> {
                boolean porDebajo = suyos >= 5;
                puntos = porDebajo || (anos != null && anos > suyos) ? 8 : 15;
                motivo = "Nivel " + c.nivel() + " (" + anosTxt + ")" + (porDebajo ? ": por debajo de tu experiencia" : "");
            }
            case MID -> {
                puntos = suyos >= 3 ? segunAnos : 3;
                motivo = "Nivel MID (" + anosTxt + ")";
            }
            case SENIOR -> {
                puntos = suyos >= 5 ? segunAnos : suyos >= 3 ? Math.min(segunAnos, 3) : 0;
                motivo = suyos >= 3 ? "Nivel SENIOR (" + anosTxt + ")" : "Nivel SENIOR";
            }
            default -> {
                if (anos == null) {
                    puntos = 8;
                    motivo = "Nivel y años no especificados: puntuación neutra";
                } else if (anos <= suyos) {
                    puntos = 15;
                    motivo = "Piden " + anos + " año/s de experiencia (0-" + suyos + ")";
                } else {
                    puntos = segunAnos;
                    motivo = "Piden " + anos + " años de experiencia";
                }
            }
        }
        return new DesgloseScore.Componente("nivel", puntos, 15, List.of(motivo));
    }

    // ---------------------------------- contrato, jornada y salario (15)

    private DesgloseScore.Componente condiciones(PerfilCandidato candidato, Condiciones c) {
        List<String> motivos = new ArrayList<>();

        int contrato = switch (c.tipoContrato()) {
            case INDEFINIDO, FORMATIVO -> 6;
            case FIJO_DISCONTINUO, TEMPORAL, PRACTICAS_CURRICULARES -> 3;
            case AUTONOMO_B2B -> 1;
            case NO_ESPECIFICADO -> 2;
        };
        motivos.add("Contrato " + c.tipoContrato() + ": " + contrato + "/6");

        BigDecimal h = c.horasSemanales();
        boolean horasIdeales = h != null && h.compareTo(new BigDecimal("37.5")) >= 0 && h.compareTo(BigDecimal.valueOf(40)) <= 0;
        int jornada = switch (c.tipoJornada()) {
            case COMPLETA -> (h == null || horasIdeales) ? 4 : 2;
            case INTENSIVA -> 3;
            case TURNOS -> 2;
            case PARCIAL -> 1;
            case NO_ESPECIFICADA -> horasIdeales ? 4 : 1;
        };
        motivos.add("Jornada " + c.tipoJornada() + (h == null ? "" : " (" + h.stripTrailingZeros().toPlainString() + " h/semana)")
                + ": " + jornada + "/4");

        // El salario del perfil es una referencia orientativa: por debajo o sin publicar resta poco,
        // y menos aún en puestos junior / entry-level.
        boolean junior = c.nivel() == Nivel.JUNIOR || c.nivel() == Nivel.ENTRY_LEVEL;
        int salario;
        if (!c.salarioExplicito()) {
            salario = junior ? 3 : 2;
            motivos.add("Salario no publicado: " + salario + "/5" + (junior ? " (junior/entry: sin penalización fuerte)" : ""));
        } else {
            String cifra = rango(c);
            if (c.periodoSalario() == PeriodoSalario.MENSUAL) {
                cifra += " (anualizado: salario mensual x 12)";
            }
            BigDecimal referencia = candidato.salarioReferencia();
            if (referencia == null) {
                salario = 5;
                motivos.add("Salario " + cifra + " publicado (tu perfil no tiene salario orientativo): 5/5");
            } else if (c.salarioMax().compareTo(referencia) >= 0) {
                salario = 5;
                motivos.add("Salario " + cifra + " ≥ referencia orientativa de " + euros(referencia) + " €: 5/5");
            } else {
                salario = junior ? 3 : 2;
                motivos.add("Salario " + cifra + " por debajo de la referencia orientativa de "
                        + euros(referencia) + " €: " + salario + "/5"
                        + (junior ? " (junior/entry: sin penalización fuerte)" : ""));
            }
        }
        return new DesgloseScore.Componente("condiciones", contrato + jornada + salario, 15, motivos);
    }

    private static String euros(BigDecimal cantidad) {
        return cantidad.stripTrailingZeros().toPlainString();
    }

    private static String rango(Condiciones c) {
        String min = euros(c.salarioMin());
        String max = euros(c.salarioMax());
        return min.equals(max) ? min + " €" : min + "-" + max + " €";
    }

    // ------------------------------------- ubicación, modalidad e idioma (15)

    private DesgloseScore.Componente ubicacion(PerfilCandidato candidato, Idioma idioma, Condiciones c) {
        List<String> motivos = new ArrayList<>();
        boolean sinCiudad = candidato.ciudadNormalizada().isEmpty();
        int puntos = switch (c.modalidad()) {
            case BARCELONA_PRESENCIAL, BARCELONA_HIBRIDO, CIUDAD_PRESENCIAL, CIUDAD_HIBRIDO, REMOTO_ESPANA -> 12;
            // Válido; un poco por detrás de las prioritarias (su ciudad / remoto en España).
            case REMOTO_INTERNACIONAL -> 10;
            case OTRA -> sinCiudad ? 6 : 0;
        };
        if (c.modalidad() != Modalidad.OTRA) {
            motivos.add("Modalidad " + c.modalidad() + ": " + puntos + "/12");
        } else if (sinCiudad) {
            motivos.add("Presencial o híbrido, y tu perfil no dice tu ciudad: puntuación neutra, 6/12");
        } else {
            motivos.add("Presencial o híbrido fuera de " + candidato.ciudad() + ": 0/12");
        }
        int puntosIdioma;
        if (candidato.idiomas().isEmpty()) {
            puntosIdioma = 2;
            motivos.add("Tu perfil no dice tus idiomas: puntuación neutra, 2/3");
        } else if (candidato.cubre(idioma)) {
            puntosIdioma = 3;
            motivos.add("Idioma cubierto por los CVs: 3/3");
        } else {
            puntosIdioma = 0;
            motivos.add("Tus CVs no cubren el idioma de la oferta (" + idioma + "): 0/3");
        }
        return new DesgloseScore.Componente("ubicacion", puntos + puntosIdioma, 15, motivos);
    }
}
