package com.careerradar.analisis;

import static com.careerradar.analisis.Ofertas.oferta;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.careerradar.dominio.Modalidad;
import com.careerradar.dominio.Nivel;
import com.careerradar.dominio.PeriodoSalario;
import com.careerradar.dominio.TipoContrato;
import com.careerradar.dominio.TipoJornada;

class ExtractorCondicionesTest {

    private final ExtractorCondiciones extractor = new ExtractorCondiciones();

    private Condiciones de(String titulo, String descripcion, String ubicacion) {
        return extractor.extraer(oferta(titulo, descripcion, ubicacion), Ofertas.PERFIL_INICIAL);
    }

    private Condiciones de(String descripcion) {
        return de("Desarrollador Java", descripcion, null);
    }

    @Test
    void sinDatosNoSeInventaNada() {
        Condiciones c = de("Desarrollador Java", "Únete a nuestro equipo.", null);
        assertThat(c.nivel()).isEqualTo(Nivel.NO_ESPECIFICADO);
        assertThat(c.anosExperienciaMin()).isNull();
        assertThat(c.tipoContrato()).isEqualTo(TipoContrato.NO_ESPECIFICADO);
        assertThat(c.tipoJornada()).isEqualTo(TipoJornada.NO_ESPECIFICADA);
        assertThat(c.horasSemanales()).isNull();
        assertThat(c.salarioMin()).isNull();
        assertThat(c.salarioMax()).isNull();
        assertThat(c.salarioExplicito()).isFalse();
        assertThat(c.modalidad()).isEqualTo(Modalidad.OTRA);
    }

    @Nested
    class Salario {

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {
                "Salario: 22.000 - 26.000 € brutos/año | 22000 | 26000",
                "Banda salarial 22.000€ a 26.000€ | 22000 | 26000",
                "Salary: €25,000 to €30,000 per year | 25000 | 30000",
                "Rango 24-28k | 24000 | 28000",
                "Retribución: 24.000 € brutos anuales | 24000 | 24000",
                "Hasta 30k brutos | 30000 | 30000",
                "Sueldo 21000 euros | 21000 | 21000",
                "Salario: €26K – €30K | 26000 | 30000",
                "€26K - €30K • Offers Equity | 26000 | 30000",
                "Salary: €28K | 28000 | 28000"})
        void leeCifrasAnualesExplicitas(String texto, BigDecimal min, BigDecimal max) {
            Condiciones c = de(texto);
            assertThat(c.salarioExplicito()).isTrue();
            assertThat(c.periodoSalario()).isEqualTo(PeriodoSalario.ANUAL);
            assertThat(c.salarioMin()).isEqualByComparingTo(min);
            assertThat(c.salarioMax()).isEqualByComparingTo(max);
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "Salario competitivo según valía",
                "15 €/hora",
                "1.200 € netos al mes",
                "Más de 10k usuarios activos",
                "Teléfono 934567890",
                "Fundada en 2015, 50.000 clientes",
                "Opción A: 24.000 €; opción B: 27.000 €",
                "Salary: $90K – $120K",
                "€15/hour, 10K followers"})
        void noGuardaSalarioSiNoEsUnaCifraClara(String texto) {
            Condiciones c = de(texto);
            assertThat(c.salarioExplicito()).isFalse();
            assertThat(c.salarioMin()).isNull();
            assertThat(c.salarioMax()).isNull();
        }
    }

    @Nested
    class SalarioMensual {

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {
                "1.500 € al mes | 18000 | 18000",
                "Salario: 1.400 € brutos/mes | 16800 | 16800",
                "1.400 - 1.600 € brutos al mes | 16800 | 19200",
                "€2,000 per month | 24000 | 24000",
                "1500 euros mensuales | 18000 | 18000"})
        void seAnualizaPorDoceYSeMarca(String texto, BigDecimal min, BigDecimal max) {
            Condiciones c = de(texto);
            assertThat(c.salarioExplicito()).isTrue();
            assertThat(c.periodoSalario()).isEqualTo(PeriodoSalario.MENSUAL);
            assertThat(c.salarioMin()).isEqualByComparingTo(min);
            assertThat(c.salarioMax()).isEqualByComparingTo(max);
        }

        @Test
        void siHayCifraAnualGanaLaAnual() {
            Condiciones c = de("24.000 € brutos anuales (2.000 € al mes)");
            assertThat(c.periodoSalario()).isEqualTo(PeriodoSalario.ANUAL);
            assertThat(c.salarioMin()).isEqualByComparingTo("24000");
        }
    }

    @Nested
    class Nivel_ {

        @ParameterizedTest
        @CsvSource({
                "Desarrollador Java Junior, JUNIOR",
                "Java Developer Jr, JUNIOR",
                "Senior Java Engineer, SENIOR",
                "Desarrollador Java Mid-level, MID",
                "Java Backend Engineer Intermediate | CyberDefence | Barcelona (Hybrid), MID",
                "Programador Java nivel intermedio, MID",
                "Desarrolladora intermedia Java, MID",
                "Desarrollador Java Semi Senior, MID",
                "Desarrollador Java Semi-Senior, MID",
                "Java Developer SSR, MID",
                "Trainee Java, ENTRY_LEVEL"})
        void delTitulo(String titulo, Nivel esperado) {
            assertThat(de(titulo, "", null).nivel()).isEqualTo(esperado);
        }

        @Test
        void elTituloGanaALaDescripcion() {
            assertThat(de("Desarrollador Junior", "Te acompañará un equipo senior", null).nivel()).isEqualTo(Nivel.JUNIOR);
        }

        @Test
        void intermediateInTheDescriptionIsUsuallyALanguageLevel() {
            assertThat(de("Desarrollador Java", "Inglés nivel intermedio. Intermediate English.", null).nivel())
                    .isEqualTo(Nivel.NO_ESPECIFICADO);
            assertThat(de("Desarrollador Java Junior", "Intermediate English", null).nivel()).isEqualTo(Nivel.JUNIOR);
        }

        @Test
        void descripcionConVariosNivelesEsNoEspecificado() {
            assertThat(de("Desarrollador", "Buscamos perfiles junior y senior", null).nivel())
                    .isEqualTo(Nivel.NO_ESPECIFICADO);
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {
                "Al menos 2 años de experiencia en Java | 2",
                "3+ years of experience with Java | 3",
                "Experiencia mínima de 1 año | 1",
                "1-2 years of professional experience | 1"})
        void anosDeExperiencia(String texto, int anos) {
            assertThat(de(texto).anosExperienciaMin()).isEqualTo(anos);
        }

        @Test
        void antiguedadDeLaEmpresaNoCuenta() {
            assertThat(de("Empresa con 25 años de experiencia en el sector").anosExperienciaMin()).isNull();
        }
    }

    @Nested
    class ContratoYJornada {

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {
                "Contrato indefinido | INDEFINIDO",
                "Permanent contract | INDEFINIDO",
                "Contrato fijo discontinuo | FIJO_DISCONTINUO",
                "Contrato temporal de 6 meses | TEMPORAL",
                "Contrato formativo | FORMATIVO",
                "Prácticas curriculares con convenio | PRACTICAS_CURRICULARES",
                "Colaboración como autónomo | AUTONOMO_B2B",
                "Contrato indefinido tras contrato temporal | NO_ESPECIFICADO"})
        void contrato(String texto, TipoContrato esperado) {
            assertThat(de(texto).tipoContrato()).isEqualTo(esperado);
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {
                "Jornada completa | COMPLETA",
                "Full-time position | COMPLETA",
                "Jornada completa con intensiva en verano | COMPLETA",
                "Media jornada de mañanas | PARCIAL",
                "Trabajo a turnos rotativos | TURNOS",
                "Jornada intensiva de 8 a 15 | INTENSIVA",
                "Jornada completa o parcial | NO_ESPECIFICADA"})
        void jornada(String texto, TipoJornada esperado) {
            assertThat(de(texto).tipoJornada()).isEqualTo(esperado);
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {
                "40 horas semanales | 40.0",
                "37,5 h/semana | 37.5",
                "Jornada de 30 horas | 30.0",
                "40 hours per week | 40.0"})
        void horas(String texto, BigDecimal horas) {
            assertThat(de(texto).horasSemanales()).isEqualByComparingTo(horas);
        }
    }

    @Nested
    class Modalidad_ {

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {
                "Oficina en Barcelona | | BARCELONA_PRESENCIAL",
                "Modelo híbrido | Barcelona | BARCELONA_HIBRIDO",
                "2 días de teletrabajo a la semana | Barcelona, Cataluña | BARCELONA_HIBRIDO",
                "100% remoto desde cualquier punto | España | REMOTO_ESPANA",
                "Fully remote within Spain | | REMOTO_ESPANA",
                "Modelo híbrido | Madrid | OTRA",
                "100% remoto | | REMOTO_INTERNACIONAL",
                "Remote position, team based in Mexico (LATAM) | | REMOTO_INTERNACIONAL",
                "Fully remote, US company | United States | REMOTO_INTERNACIONAL",
                "Remote from Germany or anywhere in the EU | Berlin | REMOTO_INTERNACIONAL",
                "Presencial | Madrid | OTRA",
                "Barcelona, no remoto | | BARCELONA_PRESENCIAL"})
        void modalidad(String descripcion, String ubicacion, Modalidad esperada) {
            assertThat(de("Desarrollador", descripcion, ubicacion).modalidad()).isEqualTo(esperada);
        }
    }

    @Test
    void tecnologiasConNombreCanonico() {
        assertThat(de("Java 21, Spring Boot, PostgreSQL, Docker, GitHub y algo de JavaScript").tecnologias())
                .containsExactly("Java", "Spring Boot", "PostgreSQL", "Docker", "Git", "JavaScript");
    }

    @Nested
    class Catalan {

        @Test
        void readsLevelContractWorkdayHoursAndSalaryInCatalan() {
            Condiciones c = de("Tècnic/a de suport", "Busquem una persona sense experiència. Contracte indefinit, "
                    + "jornada completa de 40 hores setmanals. Sou: 22.000 € bruts anuals. Model híbrid a Barcelona.", "Barcelona");
            assertThat(c.nivel()).isEqualTo(Nivel.ENTRY_LEVEL);
            assertThat(c.tipoContrato()).isEqualTo(TipoContrato.INDEFINIDO);
            assertThat(c.tipoJornada()).isEqualTo(TipoJornada.COMPLETA);
            assertThat(c.horasSemanales()).isEqualByComparingTo("40");
            assertThat(c.salarioMin()).isEqualByComparingTo("22000");
            assertThat(c.modalidad()).isEqualTo(Modalidad.BARCELONA_HIBRIDO);
        }

        @Test
        void readsYearsOfExperienceMonthlySalaryAndTeleworkInCatalan() {
            Condiciones c = de("Desenvolupador/a", "Experiència mínima de 3 anys. 1.500 € bruts mensuals. "
                    + "Contracte temporal, mitja jornada. 100% teletreball des de Catalunya.", null);
            assertThat(c.tipoContrato()).isEqualTo(TipoContrato.TEMPORAL);
            assertThat(c.tipoJornada()).isEqualTo(TipoJornada.PARCIAL);
            assertThat(c.salarioMin()).isEqualByComparingTo("18000");
            assertThat(c.periodoSalario()).isEqualTo(PeriodoSalario.MENSUAL);
            assertThat(c.modalidad()).isEqualTo(Modalidad.REMOTO_ESPANA);
            assertThat(c.anosExperienciaMin()).isEqualTo(3);
            assertThat(ExtractorCondiciones.anosExperiencia(Texto.normalizar("3 anys d'experiència en suport"))).isEqualTo(3);
        }

        @Test
        void negatedTeleworkIsNotRemote() {
            assertThat(de("Tècnic/a", "Feina presencial a Barcelona, sense teletreball.", "Barcelona").modalidad())
                    .isEqualTo(Modalidad.BARCELONA_PRESENCIAL);
        }

        @Test
        void catalanTitleIntermediIsMid() {
            assertThat(de("Programador/a Java nivell intermedi", "", null).nivel()).isEqualTo(Nivel.MID);
        }
    }
}
