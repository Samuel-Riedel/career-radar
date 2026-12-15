package com.careerradar.analisis;

import static com.careerradar.analisis.Ofertas.oferta;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.careerradar.cv.CvEstatico;
import com.careerradar.dominio.EstadoOferta;
import com.careerradar.dominio.Modalidad;
import com.careerradar.dominio.PeriodoSalario;
import com.careerradar.dominio.ProbabilidadLlamada;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class AnalizadorOfertasTest {

    /** Configuración inicial: lista negra de schema.sql y CALL_CENTER desactivada. */
    private final AnalizadorOfertas analizador =
            new AnalizadorOfertas(new ListaNegraDominiosInicial(), new CategoriasActivasIniciales());

    /** Oferta "ideal": todo explícito y alineado con el perfil DEV. Puntúa 100. */
    private static final OfertaEntrada IDEAL = oferta(
            "Desarrollador/a Backend Java Junior",
            """
            Buscamos un desarrollador junior para nuestro equipo en Barcelona (modelo híbrido).
            Tecnologías: Java, Spring Boot, PostgreSQL, Docker, Git y Maven.
            Ofrecemos contrato indefinido, jornada completa de 40 horas semanales
            y un salario de 24.000 - 28.000 € brutos anuales.
            """,
            "Barcelona");

    /** Igual que IDEAL pero sin nivel junior ni salario: puntúa exactamente 90. */
    private static final String SIN_NIVEL_NI_SALARIO = """
            Buscamos un desarrollador para nuestro equipo en Barcelona (modelo híbrido).
            Tecnologías: Java, Spring Boot, PostgreSQL, Docker, Git y Maven.
            Ofrecemos contrato indefinido, jornada completa de 40 horas semanales.
            """;

    private OfertaAnalizada aceptada(AnalizadorOfertas a, OfertaEntrada o) {
        ResultadoAnalisis r = a.analizar(o);
        assertThat(r.excluida()).as("motivos: %s", r.motivosExclusion()).isFalse();
        return r.oferta().orElseThrow();
    }

    private OfertaAnalizada aceptada(OfertaEntrada o) {
        return aceptada(analizador, o);
    }

    private static OfertaEntrada idealCon(String salario) {
        return oferta(IDEAL.titulo(), IDEAL.descripcion().replace("un salario de 24.000 - 28.000 € brutos anuales", salario),
                "Barcelona");
    }

    private static List<String> motivos(OfertaAnalizada a, String clave) {
        return a.desglose().componentes().stream().filter(c -> c.clave().equals(clave)).findFirst().orElseThrow().motivos();
    }

    // ------------------------------------------------------------------ umbral

    @Test
    void ofertaIdealPuntua100YQuedaListaParaRevisar() {
        OfertaAnalizada a = aceptada(IDEAL);
        assertThat(a.score()).isEqualTo(100);
        assertThat(a.estado()).isEqualTo(EstadoOferta.LISTA_PARA_REVISAR);
        assertThat(a.cv()).isEqualTo(CvEstatico.DEV_ES);
        assertThat(a.probabilidadLlamada()).isEqualTo(ProbabilidadLlamada.ALTA);
    }

    @Test
    void exactamente90EntraEnLaCola() {
        OfertaAnalizada a = aceptada(oferta("Desarrollador/a Backend Java", SIN_NIVEL_NI_SALARIO, "Barcelona"));
        assertThat(a.score()).isEqualTo(90);
        assertThat(a.estado()).isEqualTo(EstadoOferta.LISTA_PARA_REVISAR);
    }

    @Test
    void porDebajoDe90QuedaDetectada() {
        // La misma oferta en remoto sin país: REMOTO_INTERNACIONAL vale 10/12 en vez de 12/12 -> 88.
        OfertaAnalizada a = aceptada(oferta("Desarrollador/a Backend Java",
                SIN_NIVEL_NI_SALARIO.replace("en Barcelona (modelo híbrido)", "100% en remoto"), null));
        assertThat(a.modalidad()).isEqualTo(Modalidad.REMOTO_INTERNACIONAL);
        assertThat(a.score()).isEqualTo(88);
        assertThat(a.estado()).isEqualTo(EstadoOferta.DETECTADA);
    }

    @Test
    void probabilidadDeLlamada() {
        var calc = new CalculadoraCompatibilidad();
        assertThat(CalculadoraCompatibilidad.UMBRAL_REVISION).isEqualTo(90);
        assertThat(calc.probabilidad(80)).isEqualTo(ProbabilidadLlamada.ALTA);
        assertThat(calc.probabilidad(79)).isEqualTo(ProbabilidadLlamada.MEDIA);
        assertThat(calc.probabilidad(59)).isEqualTo(ProbabilidadLlamada.BAJA);
    }

    // ---------------------------------------------------------------- salario

    @Test
    void juniorSinSalarioPublicadoNoSePenalizaFuerte() {
        OfertaAnalizada a = aceptada(idealCon("salario a convenir"));
        assertThat(a.salarioExplicito()).isFalse();
        assertThat(a.score()).isEqualTo(98);
        assertThat(a.estado()).isEqualTo(EstadoOferta.LISTA_PARA_REVISAR);
    }

    @Test
    void juniorConSalarioBajoLaReferenciaSigueEnLaCola() {
        OfertaAnalizada a = aceptada(idealCon("un salario de 18.000 € brutos anuales"));
        assertThat(a.salarioMax()).isEqualByComparingTo("18000");
        assertThat(a.score()).isEqualTo(98);
        assertThat(a.estado()).isEqualTo(EstadoOferta.LISTA_PARA_REVISAR);
        assertThat(motivos(a, "condiciones")).anyMatch(m -> m.contains("referencia orientativa"));
    }

    @Test
    void salarioMensualSeAnualizaYSeIndicaEnElDesglose() throws Exception {
        OfertaAnalizada a = aceptada(idealCon("1.400 € brutos al mes"));
        assertThat(a.periodoSalario()).isEqualTo(PeriodoSalario.MENSUAL);
        assertThat(a.salarioMin()).isEqualByComparingTo("16800");
        assertThat(motivos(a, "condiciones")).anyMatch(m -> m.contains("salario mensual x 12"));
        assertThat(a.desgloseJson()).contains("salario mensual x 12");
    }

    // ------------------------------------------------------ remoto internacional

    @Test
    void remotoDesdeOtroPaisNoSeDescarta() {
        OfertaAnalizada a = aceptada(oferta("Java Developer Junior",
                "Fully remote role. We are a US company looking for a junior developer with Java and SQL.", "United States"));
        assertThat(a.modalidad()).isEqualTo(Modalidad.REMOTO_INTERNACIONAL);
        assertThat(motivos(a, "ubicacion")).anyMatch(m -> m.contains("REMOTO_INTERNACIONAL: 10/12"));
    }

    // ----------------------------------------------------------- ventas en frío

    @Test
    void ventaEnFrioSeGuardaMarcadaSinCambiarLaPuntuacion() {
        OfertaAnalizada a = aceptada(oferta(IDEAL.titulo(), IDEAL.descripcion() + "\nIncluye algo de cold calling.", "Barcelona"));
        assertThat(a.esVentaEnFrio()).isTrue();
        assertThat(a.ventasEnFrio()).contains("cold calling");
        assertThat(a.score()).isEqualTo(100);
    }

    @Test
    void ofertaNormalNoLlevaMarcaDeVentaEnFrio() {
        assertThat(aceptada(IDEAL).esVentaEnFrio()).isFalse();
    }

    // ------------------------------------------------------------- categorías

    @Test
    void callCenterSeDescartaMientrasSuCategoriaEsteDesactivada() {
        ResultadoAnalisis r = analizador.analizar(oferta("Teleoperador/a", "Atención telefónica a clientes en Barcelona"));
        assertThat(r.motivosExclusion()).containsExactly("CATEGORIA_INACTIVA: CALL_CENTER");
    }

    @Test
    void callCenterActivadoUsaSuCv() {
        var conCallCenter = new AnalizadorOfertas(new ListaNegraDominiosInicial(), CategoriasActivas.todas());
        OfertaAnalizada a = aceptada(conCallCenter, oferta("Teleoperador/a", "Atención telefónica a clientes en Barcelona"));
        assertThat(a.cv()).isEqualTo(CvEstatico.CALL_CENTER_ES);
    }

    @Test
    void sinPerfilSeExcluye() {
        ResultadoAnalisis r = analizador.analizar(oferta("Camarero/a", "Restaurante en Barcelona"));
        assertThat(r.motivosExclusion()).containsExactly("SIN_PERFIL: no encaja con ninguna categoría");
    }

    @Test
    void dominioBloqueadoSeExcluyeAunqueEncajeEnTodo() {
        var o = new OfertaEntrada("https://es.trabajo.org/oferta/1", "trabajo.org", "Acme",
                IDEAL.titulo(), IDEAL.descripcion(), "Barcelona");
        assertThat(analizador.analizar(o).motivosExclusion()).containsExactly("DOMINIO_BLOQUEADO: trabajo.org");
    }

    // ------------------------------------------------------- perfil y desglose

    @Test
    void springBootYaNoCuentaComoHabilidadPropia() {
        OfertaAnalizada a = aceptada(oferta("Desarrollador Java Junior", "Trabajarás con Spring Boot en Barcelona"));
        assertThat(motivos(a, "tecnologias")).contains("Coinciden 1 de 2: Java", "No están en tu stack: Spring Boot");
    }

    @Test
    void seniorFueraDeBarcelonaPuntuaBajo() {
        OfertaAnalizada a = aceptada(oferta("Senior Java Developer",
                "We are looking for a senior engineer with 6+ years of experience in Java and Kubernetes. Office in Madrid.",
                "Madrid"));
        assertThat(a.cv()).isEqualTo(CvEstatico.DEV_EN);
        assertThat(a.score()).isLessThan(60);
        assertThat(a.probabilidadLlamada()).isEqualTo(ProbabilidadLlamada.BAJA);
    }

    @Test
    void desgloseJsonTransparenteYQueSuma() throws Exception {
        OfertaAnalizada a = aceptada(IDEAL);
        JsonNode raiz = JsonMapper.builder().build().readTree(a.desgloseJson());
        assertThat(raiz.isObject()).isTrue();
        assertThat(raiz.get("total").asInt()).isEqualTo(a.score());
        assertThat(raiz.get("umbral").asInt()).isEqualTo(90);

        JsonNode componentes = raiz.get("componentes");
        assertThat(componentes).hasSize(5);
        int suma = 0;
        int maximo = 0;
        for (JsonNode c : componentes) {
            suma += c.get("puntos").asInt();
            maximo += c.get("maximo").asInt();
            assertThat(c.get("motivos").isEmpty()).isFalse();
        }
        assertThat(suma).isEqualTo(a.score());
        assertThat(maximo).isEqualTo(100);
    }

    @Test
    void calculaClavesDeDeduplicacion() {
        OfertaAnalizada a = aceptada(new OfertaEntrada(
                "https://www.InfoJobs.net/oferta/1/?utm_source=x", "InfoJobs", "Acme", "Desarrollador Java", "Java", "Barcelona"));
        assertThat(a.urlNormalizada()).isEqualTo("https://www.infojobs.net/oferta/1");
        assertThat(a.hashDedup()).hasSize(32);
    }
}
