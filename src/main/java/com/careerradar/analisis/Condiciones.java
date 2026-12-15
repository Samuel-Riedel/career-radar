package com.careerradar.analisis;

import java.math.BigDecimal;
import java.util.List;

import com.careerradar.dominio.Modalidad;
import com.careerradar.dominio.Nivel;
import com.careerradar.dominio.PeriodoSalario;
import com.careerradar.dominio.TipoContrato;
import com.careerradar.dominio.TipoJornada;

/**
 * Condiciones que el anuncio dice EXPLÍCITAMENTE. Lo que no aparece queda en
 * null o NO_ESPECIFICADO/A: nunca se estima (CLAUDE.md, regla 7).
 *
 * @param anosExperienciaMin años mínimos pedidos, o null si no lo dice
 * @param salarioMin         bruto anual en EUR (los mensuales ya multiplicados x 12), o null
 * @param salarioMax         bruto anual en EUR, o null
 * @param salarioExplicito   true solo si el anuncio da una cifra clara
 * @param periodoSalario     ANUAL o MENSUAL según venía en el anuncio; null si no hay salario
 * @param tecnologias        nombres canónicos detectados (ej. "Java", "PostgreSQL")
 */
public record Condiciones(
        Nivel nivel,
        Integer anosExperienciaMin,
        TipoContrato tipoContrato,
        TipoJornada tipoJornada,
        BigDecimal horasSemanales,
        BigDecimal salarioMin,
        BigDecimal salarioMax,
        boolean salarioExplicito,
        PeriodoSalario periodoSalario,
        Modalidad modalidad,
        List<String> tecnologias) {
}
