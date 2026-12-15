package com.careerradar.analisis;

import java.math.BigDecimal;
import java.util.List;

import com.careerradar.cv.CvEstatico;
import com.careerradar.dominio.EstadoOferta;
import com.careerradar.dominio.Idioma;
import com.careerradar.dominio.Modalidad;
import com.careerradar.dominio.Nivel;
import com.careerradar.dominio.PeriodoSalario;
import com.careerradar.dominio.Perfil;
import com.careerradar.dominio.ProbabilidadLlamada;
import com.careerradar.dominio.TipoContrato;
import com.careerradar.dominio.TipoJornada;

/**
 * Resultado del análisis de una oferta que pasó los filtros: todo lo necesario
 * para guardarla en la tabla ofertas (excepto canal de envío y cuenta, que llegan en la Fase 3).
 *
 * @param desgloseJson   el desglose ya serializado, listo para la columna JSONB
 * @param esVentaEnFrio  marca filtrable (columna es_venta_en_frio); no excluye la oferta
 * @param ventasEnFrio   frases que activaron la marca, para explicarla
 */
public record OfertaAnalizada(
        OfertaEntrada entrada,
        String urlNormalizada,
        String hashDedup,
        Perfil perfil,
        Idioma idioma,
        CvEstatico cv,
        Modalidad modalidad,
        Nivel nivel,
        BigDecimal horasSemanales,
        TipoJornada tipoJornada,
        TipoContrato tipoContrato,
        BigDecimal salarioMin,
        BigDecimal salarioMax,
        boolean salarioExplicito,
        PeriodoSalario periodoSalario,
        List<String> tecnologias,
        int score,
        DesgloseScore desglose,
        String desgloseJson,
        ProbabilidadLlamada probabilidadLlamada,
        EstadoOferta estado,
        boolean esVentaEnFrio,
        List<String> ventasEnFrio) {
}
