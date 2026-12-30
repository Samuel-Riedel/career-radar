package com.careerradar.analisis;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import com.careerradar.cv.CvEstatico;
import com.careerradar.dedup.ClaveDeduplicacion;
import com.careerradar.dominio.EstadoOferta;
import com.careerradar.dominio.Idioma;
import com.careerradar.dominio.Perfil;

import tools.jackson.databind.json.JsonMapper;

/**
 * Pasos 2-5 del flujo: filtros → perfil + idioma + CV → condiciones → puntuación → estado inicial.
 * Solo se procesan las categorías activas (categorias_usuario) del usuario, y se puntúa con su perfil.
 * Las ventas en frío no se excluyen: se marcan con {@code esVentaEnFrio} para filtrarlas en el dashboard.
 * No guarda nada ni envía nada: solo analiza.
 */
@Component
public class AnalizadorOfertas {

    private final FiltroExclusion filtro;
    private final CategoriasActivas categorias;
    private final PerfilesCandidato perfiles;
    private final ClasificadorPerfil clasificador = new ClasificadorPerfil();
    private final DetectorIdioma detectorIdioma = new DetectorIdioma();
    private final ExtractorCondiciones extractor = new ExtractorCondiciones();
    private final CalculadoraCompatibilidad calculadora = new CalculadoraCompatibilidad();
    private final JsonMapper json = JsonMapper.builder().build();

    public AnalizadorOfertas(ListaNegraDominios listaNegra, CategoriasActivas categorias, PerfilesCandidato perfiles) {
        this.filtro = new FiltroExclusion(listaNegra);
        this.categorias = categorias;
        this.perfiles = perfiles;
    }

    /**
     * A category suggested by whoever sends the offer (Samuel's daily sheet).
     *
     * @param category the suggested category
     * @param forced   true: always use it; false: use it only when the keywords find no category
     */
    public record CategoryHint(Perfil category, boolean forced) {
    }

    /** @param hint suggested category, or null */
    public ResultadoAnalisis analizar(int usuarioId, OfertaEntrada entrada, CategoryHint hint) {
        List<String> motivos = new ArrayList<>();
        FiltroExclusion.Resultado filtrado = filtro.evaluar(entrada);
        filtrado.motivos().forEach(m -> motivos.add(m.categoria() + ": " + m.detalle()));

        ClasificadorPerfil.Resultado clasificacion = clasificador.clasificar(entrada);
        if (hint != null && (hint.forced() || clasificacion.perfil().isEmpty())) {
            clasificacion = clasificacion.withCategory(hint.category());
        }
        if (clasificacion.perfil().isEmpty()) {
            motivos.add("SIN_PERFIL: no encaja con ninguna categoría");
        } else if (!categorias.activas(usuarioId).contains(clasificacion.perfil().get())) {
            motivos.add("CATEGORIA_INACTIVA: " + clasificacion.perfil().get());
        }
        if (!motivos.isEmpty()) {
            return ResultadoAnalisis.excluida(motivos);
        }

        Perfil perfil = clasificacion.perfil().get();
        Idioma idioma = detectorIdioma.detectar(entrada);
        CvEstatico cv = CvEstatico.para(perfil, idioma);
        PerfilCandidato candidato = perfiles.de(usuarioId);
        Condiciones c = extractor.extraer(entrada, candidato);
        DesgloseScore desglose = calculadora.calcular(candidato, perfil, idioma, clasificacion, c);
        int score = desglose.total();

        // Solo llega aquí si pasó todos los filtros de exclusión.
        EstadoOferta estado = score >= CalculadoraCompatibilidad.UMBRAL_REVISION
                ? EstadoOferta.LISTA_PARA_REVISAR
                : EstadoOferta.DETECTADA;

        return ResultadoAnalisis.aceptada(new OfertaAnalizada(
                entrada,
                ClaveDeduplicacion.normalizarUrl(entrada.url()),
                ClaveDeduplicacion.hash(entrada.empresa(), entrada.titulo(), entrada.portalOrigen()),
                perfil, idioma, cv,
                c.modalidad(), c.nivel(), c.horasSemanales(), c.tipoJornada(), c.tipoContrato(),
                c.salarioMin(), c.salarioMax(), c.salarioExplicito(), c.periodoSalario(), c.tecnologias(),
                score, desglose, json.writeValueAsString(desglose),
                calculadora.probabilidad(score), estado,
                filtrado.esVentaEnFrio(), filtrado.ventasEnFrio()));
    }
}
