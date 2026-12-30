package com.careerradar.analisis;

import static com.careerradar.analisis.Ofertas.oferta;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.careerradar.cv.CvEstatico;
import com.careerradar.dominio.EstadoOferta;
import com.careerradar.dominio.Idioma;
import com.careerradar.dominio.Modalidad;
import com.careerradar.dominio.PeriodoSalario;
import com.careerradar.dominio.Perfil;
import com.careerradar.dominio.ProbabilidadLlamada;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class AnalizadorOfertasTest {

    /** Configuración inicial: lista negra de schema.sql y CALL_CENTER desactivada. */
    private final AnalizadorOfertas analizador =
            new AnalizadorOfertas(Ofertas.LISTA_INICIAL, Ofertas.CATEGORIAS_INICIALES, u -> Ofertas.PERFIL_INICIAL);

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
        ResultadoAnalisis r = a.analizar(1, o, null);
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

    // ------------------------------------------------- profile of each user (7.1 and 7.2)

    private static AnalizadorOfertas analizadorCon(PerfilCandidato perfil) {
        return new AnalizadorOfertas(Ofertas.LISTA_INICIAL, Ofertas.CATEGORIAS_INICIALES, u -> perfil);
    }

    private static int puntos(OfertaAnalizada a, String clave) {
        return a.desglose().componentes().stream().filter(c -> c.clave().equals(clave)).findFirst().orElseThrow().puntos();
    }

    @Test
    void anEmptyProfileScoresNeutrallyAndSaysWhy() {
        OfertaAnalizada a = aceptada(analizadorCon(PerfilCandidato.VACIO), IDEAL);
        assertThat(puntos(a, "tecnologias")).isEqualTo(10);
        assertThat(motivos(a, "tecnologias").getFirst()).contains("Tu perfil no tiene habilidades");
        assertThat(puntos(a, "condiciones")).isEqualTo(15);
        assertThat(motivos(a, "condiciones")).anyMatch(m -> m.contains("no tiene salario orientativo"));
        assertThat(puntos(a, "nivel")).isEqualTo(8);
        assertThat(motivos(a, "nivel").getFirst()).contains("no dice tu experiencia");
        assertThat(puntos(a, "ubicacion")).isEqualTo(6 + 2);
        assertThat(motivos(a, "ubicacion")).anyMatch(m -> m.contains("no dice tu ciudad")).anyMatch(m -> m.contains("no dice tus idiomas"));
        assertThat(a.score()).isEqualTo(71);
    }

    @Test
    void theScoreUsesTheSkillsAndTheSalaryOfTheProfile() {
        var perfil = perfil("35000.00", "Barcelona", 2, Set.of(Idioma.ES), "Docker");
        OfertaAnalizada a = aceptada(analizadorCon(perfil), IDEAL);
        assertThat(puntos(a, "tecnologias")).isEqualTo(6); // 1 of the 4 that make a full match
        assertThat(motivos(a, "condiciones")).anyMatch(m -> m.contains("por debajo de la referencia orientativa de 35000 €"));
        assertThat(aceptada(IDEAL).score()).isEqualTo(100);
    }

    private static PerfilCandidato perfil(String salario, String ciudad, Integer anos, Set<Idioma> idiomas, String... habilidades) {
        return new PerfilCandidato(new BigDecimal(salario), ciudad, anos, idiomas,
                Stream.of(habilidades).map(h -> new PerfilCandidato.Habilidad(h, Set.of())).toList());
    }

    /** The category is given by hand: a category of their own for other sectors comes in Phase 8. */
    private static OfertaAnalizada enOtroSector(PerfilCandidato perfil, OfertaEntrada o) {
        return analizadorCon(perfil).analizar(1, o, new AnalizadorOfertas.CategoryHint(Perfil.BACK_OFFICE, true)).oferta().orElseThrow();
    }

    private static final OfertaEntrada ENFERMERIA = oferta("Enfermero/a para residencia",
            "Buscamos enfermera para nuestra residencia en Zaragoza. Requisitos: experiencia mínima de 4 años en geriatría, "
            + "curas y administración de medicación. Contrato indefinido, jornada completa. Salario de 28.000 € brutos anuales.", "Zaragoza");

    @Test
    void aProfileFromAnotherSectorAndCityGetsItsOwnScore() {
        var enfermera = perfil("26000", "Zaragoza, España", 8, Set.of(Idioma.ES), "Geriatría", "curas", "pediatría", "carnet B");
        OfertaAnalizada a = enOtroSector(enfermera, ENFERMERIA);
        assertThat(a.modalidad()).isEqualTo(Modalidad.CIUDAD_PRESENCIAL);
        assertThat(a.tecnologias()).containsExactly("Geriatría", "curas");
        assertThat(puntos(a, "tecnologias")).isEqualTo(20); // 2 of the 3 that make a full match
        assertThat(motivos(a, "tecnologias")).anyMatch(m -> m.contains("nombra 2 de tus habilidades propias (con 3 ya es el máximo)"));
        assertThat(puntos(a, "nivel")).isEqualTo(15);
        assertThat(puntos(a, "ubicacion")).isEqualTo(15);

        // The same offer for Samuel: another city, more experience than suits him and no skill of his.
        OfertaAnalizada s = enOtroSector(Ofertas.PERFIL_INICIAL, ENFERMERIA);
        assertThat(s.modalidad()).isEqualTo(Modalidad.OTRA);
        assertThat(s.tecnologias()).isEmpty();
        assertThat(puntos(s, "nivel")).isEqualTo(3);
        assertThat(motivos(s, "ubicacion")).contains("Presencial o híbrido fuera de Barcelona: 0/12");
    }

    @Test
    void barcelonaIsNotSpecialForSomeoneFromAnotherCity() {
        var deMadrid = perfil("20000", "madrid", 2, Set.of(Idioma.ES), "Java");
        assertThat(aceptada(analizadorCon(deMadrid), IDEAL).modalidad()).isEqualTo(Modalidad.OTRA);
        OfertaEntrada hibrido = oferta("Desarrollador Java", "Modelo híbrido en Madrid.", null);
        assertThat(aceptada(analizadorCon(deMadrid), hibrido).modalidad()).isEqualTo(Modalidad.CIUDAD_HIBRIDO);
        assertThat(aceptada(hibrido).modalidad()).isEqualTo(Modalidad.OTRA);
        OfertaEntrada remoto = oferta("Desarrollador Java", "100% remoto, equipo en Madrid.", null);
        assertThat(aceptada(analizadorCon(deMadrid), remoto).modalidad()).isEqualTo(Modalidad.REMOTO_ESPANA);
        // "BCN" is Barcelona, written by the offer or by the user.
        assertThat(aceptada(analizadorCon(perfil("20000", "BCN", 2, Set.of(Idioma.ES))), IDEAL).modalidad())
                .isEqualTo(Modalidad.BARCELONA_HIBRIDO);
    }

    @ParameterizedTest
    @CsvSource({
            // years that suit the user, title, description, points
            "2, Java Junior, , 15", "2, Java Junior, Experiencia mínima de 3 años, 8", "2, Java Mid, , 3", "2, Java Senior, , 0",
            "2, Java, Experiencia mínima de 2 años, 15", "2, Java, Experiencia mínima de 4 años, 3", "2, Java, Experiencia mínima de 5 años, 0",
            "0, Java, Experiencia mínima de 1 año, 3", "4, Java Mid, , 15", "4, Java Senior, , 3", "4, Java Senior, Experiencia mínima de 8 años, 0",
            "8, Java Senior, Experiencia mínima de 8 años, 15", "8, Java Senior, , 15", "8, Java Mid, Experiencia mínima de 3 años, 15",
            "8, Java Junior, , 8", "8, Java, , 8"})
    void theLevelIsComparedWithTheExperienceOfTheUser(int anos, String titulo, String descripcion, int puntos) {
        var a = aceptada(analizadorCon(perfil("20000", "Barcelona", anos, Set.of(Idioma.ES), "Java")), oferta(titulo, descripcion));
        assertThat(puntos(a, "nivel")).as(motivos(a, "nivel").toString()).isEqualTo(puntos);
    }

    @Test
    void theLanguageCountsOnlyIfTheCvsOfTheUserCoverIt() {
        OfertaEntrada ingles = oferta("Java Developer", "We are looking for a developer to join our team. You will work with Java.", "Barcelona");
        OfertaEntrada catalan = oferta("Programador/a Java", "Busquem una persona amb experiència per al nostre equip. Feina a Barcelona.", "Barcelona");
        var soloEspanol = analizadorCon(perfil("20000", "Barcelona", 2, Set.of(Idioma.ES), "Java"));
        assertThat(puntos(aceptada(soloEspanol, ingles), "ubicacion")).isEqualTo(12);
        assertThat(motivos(aceptada(soloEspanol, ingles), "ubicacion")).anyMatch(m -> m.contains("no cubren el idioma"));
        // Catalan offers use the Spanish CV.
        assertThat(aceptada(soloEspanol, catalan).idioma()).isEqualTo(Idioma.CA);
        assertThat(puntos(aceptada(soloEspanol, catalan), "ubicacion")).isEqualTo(15);
        assertThat(puntos(aceptada(ingles), "ubicacion")).isEqualTo(15);
    }

    @Test
    void ownSkillsOnlyAddAndCatalogueOnesKeepTheirName() {
        assertThat(new PerfilCandidato.Habilidad("postgres", Set.of()).nombre()).isEqualTo("PostgreSQL");
        assertThat(new PerfilCandidato.Habilidad(" Atención al público ", Set.of()).nombre()).isEqualTo("Atención al público");
        var mixto = perfil("20000", "Barcelona", 2, Set.of(Idioma.ES), "java", "scrum", "???");
        // None of their own skills in the offer: same result as without them.
        assertThat(puntos(aceptada(analizadorCon(mixto), oferta("Programador", "Java")), "tecnologias")).isEqualTo(25);
        assertThat(puntos(aceptada(analizadorCon(mixto), oferta("Programador", "Sin más datos")), "tecnologias")).isEqualTo(10);
        // Kubernetes is missing (0 of 1), but finding "scrum" never scores below neutral.
        assertThat(puntos(aceptada(analizadorCon(mixto), oferta("Programador", "Kubernetes")), "tecnologias")).isZero();
        assertThat(puntos(aceptada(analizadorCon(mixto), oferta("Programador", "Kubernetes y Scrum")), "tecnologias")).isEqualTo(18);
    }

    @Test
    void aSkillCanCountOnlyInSomeCategories() {
        assertThat(Ofertas.PERFIL_INICIAL.domina(Perfil.BACK_OFFICE, "Excel")).isTrue();
        assertThat(Ofertas.PERFIL_INICIAL.domina(Perfil.DEV, "Excel")).isFalse();
        assertThat(Ofertas.PERFIL_INICIAL.tiene("Excel")).isTrue();
        assertThat(Ofertas.PERFIL_INICIAL.tiene("Kubernetes")).isFalse();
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
        ResultadoAnalisis r = analizador.analizar(1, oferta("Teleoperador/a", "Atención telefónica a clientes en Barcelona"), null);
        assertThat(r.motivosExclusion()).containsExactly("CATEGORIA_INACTIVA: CALL_CENTER");
    }

    @Test
    void callCenterActivadoUsaSuCv() {
        var conCallCenter = new AnalizadorOfertas(Ofertas.LISTA_INICIAL, CategoriasActivas.todas(), u -> Ofertas.PERFIL_INICIAL);
        OfertaAnalizada a = aceptada(conCallCenter, oferta("Teleoperador/a", "Atención telefónica a clientes en Barcelona"));
        assertThat(a.cv()).isEqualTo(CvEstatico.CALL_CENTER_ES);
    }

    @Test
    void sinPerfilSeExcluye() {
        ResultadoAnalisis r = analizador.analizar(1, oferta("Camarero/a", "Restaurante en Barcelona"), null);
        assertThat(r.motivosExclusion()).containsExactly("SIN_PERFIL: no encaja con ninguna categoría");
    }

    @Test
    void dominioBloqueadoSeExcluyeAunqueEncajeEnTodo() {
        var o = new OfertaEntrada("https://es.trabajo.org/oferta/1", "trabajo.org", "Acme",
                IDEAL.titulo(), IDEAL.descripcion(), "Barcelona");
        assertThat(analizador.analizar(1, o, null).motivosExclusion()).containsExactly("DOMINIO_BLOQUEADO: trabajo.org");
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
