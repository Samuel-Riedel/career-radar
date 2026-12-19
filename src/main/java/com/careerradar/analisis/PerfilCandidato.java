package com.careerradar.analisis;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import com.careerradar.dominio.Perfil;

/**
 * Lo que el candidato SABE de verdad, según CLAUDE.md (sección 4).
 * Si tu stack cambia, cámbialo aquí: es lo único que usa la puntuación de tecnologías.
 * Los nombres deben coincidir con los del catálogo de {@link Tecnologias}.
 */
public final class PerfilCandidato {

    private PerfilCandidato() {
    }

    static final List<String> STACK_COMUN = List.of("Java", "SQL", "PostgreSQL", "Linux", "Docker", "Git", "Maven", "Python");

    static final Map<Perfil, List<String>> STACK_EXTRA = Map.of(
            Perfil.DEV, List.of(),
            Perfil.IT, List.of(),
            Perfil.MOD_OPS, List.of("OSINT", "Excel", "Google Sheets"),
            Perfil.CALL_CENTER, List.of(),
            Perfil.BACK_OFFICE, List.of("Excel", "Jira", "Google Sheets"),
            Perfil.EXPLORAR, List.of());

    static boolean domina(Perfil perfil, String tecnologia) {
        return STACK_COMUN.contains(tecnologia) || STACK_EXTRA.get(perfil).contains(tecnologia);
    }

    /** Whether the technology is in the candidate's stack (any category). Used by the dashboard ranking. */
    public static boolean isInCandidateStack(String technology) {
        return STACK_COMUN.contains(technology) || STACK_EXTRA.values().stream().anyMatch(l -> l.contains(technology));
    }

    /** Referencia ORIENTATIVA de salario bruto anual: no descarta ni penaliza fuerte por debajo. */
    public static final BigDecimal SALARIO_REFERENCIA = BigDecimal.valueOf(20_000);
}
