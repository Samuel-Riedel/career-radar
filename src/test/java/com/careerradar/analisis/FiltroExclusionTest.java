package com.careerradar.analisis;

import static com.careerradar.analisis.Ofertas.conUrl;
import static com.careerradar.analisis.Ofertas.oferta;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.careerradar.analisis.FiltroExclusion.Categoria;

class FiltroExclusionTest {

    private final FiltroExclusion filtro = new FiltroExclusion(ListaNegraDominios.fija(ListaNegraDominiosInicial.INICIALES));

    @Nested
    class DominiosBloqueados {

        @ParameterizedTest
        @ValueSource(strings = {
                "https://www.jobleads.com/es/job/123",
                "https://jobleads.com/job/1",
                "https://es.trabajo.org/oferta-1",
                "https://trabajo.org/x",
                "HTTPS://ES.TRABAJO.ORG/oferta"})
        void excluyeDominiosYSubdominios(String url) {
            var r = filtro.evaluar(conUrl(url));
            assertThat(r.motivos()).extracting(FiltroExclusion.Motivo::categoria).containsExactly(Categoria.DOMINIO_BLOQUEADO);
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "https://www.infojobs.net/barcelona/desarrollador/of-i123",
                "https://www.linkedin.com/jobs/view/123",
                "https://mitrabajo.org/oferta",
                "https://trabajo.org.example.com/x"})
        void noExcluyeDominiosParecidos(String url) {
            assertThat(filtro.evaluar(conUrl(url)).excluida()).isFalse();
        }

        @Test
        void urlMalFormadaConDominioBloqueado() {
            assertThat(filtro.evaluar(conUrl("es.trabajo.org/oferta con espacios")).excluida()).isTrue();
        }

        @Test
        void laListaSeLeeEnCadaEvaluacionSinRecompilar() {
            List<String> lista = new java.util.ArrayList<>(List.of("ejemplo-malo.com"));
            var editable = new FiltroExclusion(() -> lista);
            assertThat(editable.evaluar(conUrl("https://www.jobleads.com/1")).excluida()).isFalse();
            assertThat(editable.evaluar(conUrl("https://ofertas.ejemplo-malo.com/1")).excluida()).isTrue();

            // Se "desactiva" un dominio y se "activa" otro: el siguiente análisis ya lo usa.
            lista.remove("ejemplo-malo.com");
            lista.add("jobleads.com");
            assertThat(editable.evaluar(conUrl("https://ofertas.ejemplo-malo.com/1")).excluida()).isFalse();
            assertThat(editable.evaluar(conUrl("https://www.jobleads.com/1")).excluida()).isTrue();
        }
    }

    @Nested
    class VentasEnFrio {

        @ParameterizedTest
        @ValueSource(strings = {
                "Comercial con cold calling",
                "Ventas puerta a puerta",
                "Door-to-door sales representative",
                "Agente de televenta",
                "Captación a puerta fría",
                "SDR: llamadas en frío a empresas"})
        void seMarcanPeroNoSeExcluyen(String titulo) {
            var r = filtro.evaluar(oferta(titulo, ""));
            assertThat(r.excluida()).isFalse();
            assertThat(r.esVentaEnFrio()).isTrue();
            assertThat(r.ventasEnFrio()).isNotEmpty();
        }

        @Test
        void sinColdCallingNoSeMarca() {
            var r = filtro.evaluar(oferta("Account manager junior", "Gestión de cartera, without cold calling"));
            assertThat(r.esVentaEnFrio()).isFalse();
        }
    }

    @Test
    void laAtencionTelefonicaNoSeFiltraAqui() {
        // Es la categoría CALL_CENTER (ClasificadorPerfil), no una exclusión.
        var r = filtro.evaluar(oferta("Teleoperador/a", "Atención telefónica a clientes"));
        assertThat(r.excluida()).isFalse();
    }

    @Test
    void ofertaLimpiaPasaSinMarcas() {
        var r = filtro.evaluar(oferta("Desarrollador Java Junior", "Spring Boot, PostgreSQL, Docker. Barcelona híbrido."));
        assertThat(r.excluida()).isFalse();
        assertThat(r.esVentaEnFrio()).isFalse();
        assertThat(r.resumen()).isEmpty();
    }
}
