package com.careerradar.analisis;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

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

    public DesgloseScore calcular(Perfil perfil, ClasificadorPerfil.Resultado clasificacion, Condiciones c) {
        List<DesgloseScore.Componente> componentes = List.of(
                rol(perfil, clasificacion),
                tecnologias(perfil, c),
                nivel(c),
                condiciones(c),
                ubicacion(c));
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

    private DesgloseScore.Componente tecnologias(Perfil perfil, Condiciones c) {
        List<String> pedidas = c.tecnologias();
        if (pedidas.isEmpty()) {
            return new DesgloseScore.Componente("tecnologias", 10, 25,
                    List.of("La oferta no menciona tecnologías reconocibles: puntuación neutra"));
        }
        List<String> dominadas = pedidas.stream().filter(t -> PerfilCandidato.domina(perfil, t)).toList();
        List<String> faltan = pedidas.stream().filter(t -> !dominadas.contains(t)).toList();
        // Con 4 coincidencias ya es encaje completo aunque pidan muchas más.
        int base = Math.min(pedidas.size(), 4);
        int puntos = (int) Math.round(25.0 * Math.min(dominadas.size(), base) / base);
        List<String> motivos = new ArrayList<>();
        motivos.add("Coinciden " + dominadas.size() + " de " + pedidas.size() + ": " + String.join(", ", dominadas));
        if (!faltan.isEmpty()) {
            motivos.add("No están en tu stack: " + String.join(", ", faltan));
        }
        return new DesgloseScore.Componente("tecnologias", puntos, 25, motivos);
    }

    // --------------------------------------------------------- nivel (15)

    private DesgloseScore.Componente nivel(Condiciones c) {
        Integer anos = c.anosExperienciaMin();
        String anosTxt = anos == null ? "años no indicados" : anos + " año/s pedidos";
        int puntos;
        String motivo;
        switch (c.nivel()) {
            case JUNIOR, ENTRY_LEVEL -> {
                puntos = (anos != null && anos > 2) ? 8 : 15;
                motivo = "Nivel " + c.nivel() + " (" + anosTxt + ")";
            }
            case MID -> {
                puntos = 3;
                motivo = "Nivel MID (" + anosTxt + ")";
            }
            case SENIOR -> {
                puntos = 0;
                motivo = "Nivel SENIOR";
            }
            default -> {
                if (anos == null) {
                    puntos = 8;
                    motivo = "Nivel y años no especificados: puntuación neutra";
                } else if (anos <= 2) {
                    puntos = 15;
                    motivo = "Piden " + anos + " año/s de experiencia (0-2)";
                } else if (anos <= 4) {
                    puntos = 3;
                    motivo = "Piden " + anos + " años de experiencia";
                } else {
                    puntos = 0;
                    motivo = "Piden " + anos + " años de experiencia";
                }
            }
        }
        return new DesgloseScore.Componente("nivel", puntos, 15, List.of(motivo));
    }

    // ---------------------------------- contrato, jornada y salario (15)

    private DesgloseScore.Componente condiciones(Condiciones c) {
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

        // El salario de referencia es orientativo: por debajo o sin publicar resta poco,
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
            if (c.salarioMax().compareTo(PerfilCandidato.SALARIO_REFERENCIA) >= 0) {
                salario = 5;
                motivos.add("Salario " + cifra + " ≥ referencia orientativa de " + PerfilCandidato.SALARIO_REFERENCIA + " €: 5/5");
            } else {
                salario = junior ? 3 : 2;
                motivos.add("Salario " + cifra + " por debajo de la referencia orientativa de "
                        + PerfilCandidato.SALARIO_REFERENCIA + " €: " + salario + "/5"
                        + (junior ? " (junior/entry: sin penalización fuerte)" : ""));
            }
        }
        return new DesgloseScore.Componente("condiciones", contrato + jornada + salario, 15, motivos);
    }

    private static String rango(Condiciones c) {
        String min = c.salarioMin().stripTrailingZeros().toPlainString();
        String max = c.salarioMax().stripTrailingZeros().toPlainString();
        return min.equals(max) ? min + " €" : min + "-" + max + " €";
    }

    // ------------------------------------- ubicación, modalidad e idioma (15)

    private DesgloseScore.Componente ubicacion(Condiciones c) {
        List<String> motivos = new ArrayList<>();
        int puntos = switch (c.modalidad()) {
            case BARCELONA_PRESENCIAL, BARCELONA_HIBRIDO, REMOTO_ESPANA -> 12;
            // Válido; un poco por detrás de las prioritarias (Barcelona / remoto en España).
            case REMOTO_INTERNACIONAL -> 10;
            case OTRA -> 0;
        };
        motivos.add(c.modalidad() == Modalidad.OTRA
                ? "Presencial o híbrido fuera de Barcelona: 0/12"
                : "Modalidad " + c.modalidad() + ": " + puntos + "/12");
        // ES y EN tienen CV; las ofertas en catalán usan el CV en español.
        puntos += 3;
        motivos.add("Idioma cubierto por los CVs: 3/3");
        return new DesgloseScore.Componente("ubicacion", puntos, 15, motivos);
    }
}
