package com.careerradar.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

class SearchUnitTest {

    @Test
    void htmlBecomesPlainText() {
        assertThat(Html.toText("<p>Buscamos <strong>Java</strong> junior.</p><ul><li>Docker</li><li>SQL &amp; Linux</li></ul>"))
                .isEqualTo("Buscamos Java junior.\nDocker\nSQL & Linux");
        assertThat(Html.toText("&lt;p&gt;Salario 24.000 &amp;euro; brutos&lt;/p&gt;")).isEqualTo("Salario 24.000 € brutos");
        assertThat(Html.toText("Programaci&oacute;n &#233; &#x41;")).isEqualTo("Programación é A");
        assertThat(Html.toText("   ")).isNull();
        assertThat(Html.toText(null)).isNull();
    }

    @Test
    void companyBoardsKeepOnlyBarcelonaSpainOrRemote() {
        assertThat(LocationFilter.relevant("Barcelona, Spain", "barcelona")).isTrue();
        assertThat(LocationFilter.relevant("Remote - EMEA", "barcelona")).isTrue();
        assertThat(LocationFilter.relevant("Madrid, España", "barcelona")).isTrue();
        assertThat(LocationFilter.relevant("Cataluña", "barcelona")).isTrue();
        assertThat(LocationFilter.relevant("New York, NY", "barcelona")).isFalse();
        assertThat(LocationFilter.relevant("Lisbon", "barcelona")).isFalse();
        assertThat(LocationFilter.relevant(null, "barcelona")).isFalse();
        // Boards often write the city without the country.
        assertThat(LocationFilter.relevant("Las Palmas (office)", "las palmas")).isTrue();
        assertThat(LocationFilter.relevant("Málaga", "malaga")).isTrue();
        assertThat(LocationFilter.relevant("Málaga", "barcelona")).isFalse();
        assertThat(LocationFilter.relevant("Lisbon", "")).isFalse();
    }

    @Test
    void blockedDomainsIncludeSubdomains() {
        List<String> blocked = List.of("jobleads.com", "trabajo.org");
        assertThat(SearchRunner.isBlocked("es.trabajo.org", blocked)).isTrue();
        assertThat(SearchRunner.isBlocked("jobleads.com", blocked)).isTrue();
        assertThat(SearchRunner.isBlocked("notjobleads.com", blocked)).isFalse();
        assertThat(SearchRunner.isBlocked(null, blocked)).isFalse();
        assertThat(JoobleClient.domain("https://www.JobLeads.com/x")).isEqualTo("jobleads.com");
        assertThat(JoobleClient.domain("es.trabajo.org")).isEqualTo("es.trabajo.org");
    }

    @Test
    void boardNamesMustBeSimpleSlugs() throws Exception {
        assertThat(GreenhouseClient.slug(" Wallapop ")).isEqualTo("wallapop");
        assertThatThrownBy(() -> GreenhouseClient.slug("../admin")).isInstanceOf(SourceException.class);
        assertThatThrownBy(() -> GreenhouseClient.slug("a/b?c=1")).isInstanceOf(SourceException.class);
    }

    @Test
    void exclusionReasonsAreShortAndReadable() {
        assertThat(SearchRunner.reason(java.util.List.of("SIN_PERFIL: no encaja con ninguna categoría"))).isEqualTo("sin categoría");
        assertThat(SearchRunner.reason(java.util.List.of("CATEGORIA_INACTIVA: CALL_CENTER"))).isEqualTo("categoría desactivada");
        assertThat(SearchRunner.reason(java.util.List.of("DOMINIO_BLOQUEADO: jobleads.com"))).isEqualTo("dominio bloqueado");
        assertThat(SearchRunner.reason(java.util.List.of())).isEqualTo("otro motivo");
    }

    @Test
    void feinaActivaWordsMustStartAWordOfTheTitle() {
        assertThat(FeinaActivaClient.matches("TÈCNIC/A INFORMÀTIC/A", FeinaActivaClient.words("informat"))).isTrue();
        assertThat(FeinaActivaClient.matches("Técnico/a Informático/a", FeinaActivaClient.words("Informát"))).isTrue();
        assertThat(FeinaActivaClient.matches("TÉCNICO/A IT SOPORTE N2", FeinaActivaClient.words("soporte it"))).isTrue();
        assertThat(FeinaActivaClient.matches("DESINFORMACIÓ", FeinaActivaClient.words("informa"))).isFalse();
        assertThat(FeinaActivaClient.matches("ORIENTADOR/A LABORAL", FeinaActivaClient.words("it"))).isFalse();
        assertThat(FeinaActivaClient.words("  ")).isEmpty();
    }

    @Test
    void feinaActivaConditionsAreWrittenInSpanishWordForWord() {
        assertThat(FeinaActivaClient.contract("Contracte laboral indefinit")).isEqualTo("Contrato indefinido");
        assertThat(FeinaActivaClient.contract("Contracte laboral temporal (6 mesos)")).isEqualTo("Contrato temporal (6 meses)");
        assertThat(FeinaActivaClient.contract("Contracte mercantil (només ofertes)")).isEqualTo("Contrato mercantil (autónomo)");
        assertThat(FeinaActivaClient.contract("Contracte laboral indiferent")).isNull();
        assertThat(FeinaActivaClient.workday("Jornada parcial (20 hores - jornada setmanal)")).isEqualTo("Jornada parcial (20 horas semanales)");
        assertThat(FeinaActivaClient.workday("Jornada indiferent")).isNull();
        assertThat(FeinaActivaClient.salary("1500", "1600")).isEqualTo("1500 - 1600 € brutos al mes");
        assertThat(FeinaActivaClient.salary("820", "820")).isEqualTo("820 € brutos al mes");
        assertThat(FeinaActivaClient.salary(null, null)).isNull();
        assertThat(FeinaActivaClient.location("SANT CUGAT DEL VALLÈS", "BARCELONA")).isEqualTo("Sant Cugat Del Vallès, Barcelona");
    }

    @Test
    void feinaActivaRefusesXmlWithADoctype() {
        String evil = "<?xml version=\"1.0\"?><!DOCTYPE x [<!ENTITY e SYSTEM \"file:///etc/passwd\">]>"
                + "<ofertes><feinaactiva><ad><url>u</url><title>&e;</title></ad></feinaactiva></ofertes>";
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> FeinaActivaClient.parse(evil)).isInstanceOf(SourceException.class);
    }

    @Test
    void infoJobsProvinceNamesBecomeItsDictionaryKeys() {
        assertThat(InfoJobsClient.provinceSlug("Barcelona")).isEqualTo("barcelona");
        assertThat(InfoJobsClient.provinceSlug("Santa Cruz de Tenerife")).isEqualTo("santa-cruz-de-tenerife");
        assertThat(InfoJobsClient.provinceSlug("  Málaga ")).isEqualTo("malaga");
        assertThat(InfoJobsClient.provinceSlug("")).isNull();
        assertThat(InfoJobsClient.provinceSlug(null)).isNull();
    }

    @Test
    void infoJobsSalaryAndLocationAreWrittenAsPublished() {
        var json = tools.jackson.databind.json.JsonMapper.builder().build();
        var offer = json.readTree("""
                {"city": "Sant Cugat del Vallès", "province": {"id": 9, "value": "Barcelona"},
                 "teleworking": {"id": 2, "value": "Solo teletrabajo"},
                 "salaryMin": {"id": 5, "value": "1.400 €"}, "salaryPeriod": {"id": 2, "value": "Bruto/mes"}}""");
        assertThat(InfoJobsClient.salary(offer)).isEqualTo("1.400 € Bruto/mes");
        assertThat(InfoJobsClient.location(offer)).isEqualTo("Sant Cugat del Vallès, Barcelona (Solo teletrabajo)");
        var noSalary = json.readTree("""
                {"city": "Barcelona", "province": {"id": 9, "value": "Barcelona"},
                 "salaryMin": {"id": 0, "value": "(seleccionar)"}, "salaryDescription": ""}""");
        assertThat(InfoJobsClient.salary(noSalary)).isNull();
        assertThat(InfoJobsClient.location(noSalary)).isEqualTo("Barcelona");
        assertThat(InfoJobsClient.salary(json.readTree("{\"salaryDescription\": \"18.000€ - 21.000€ Bruto/año\"}")))
                .isEqualTo("18.000€ - 21.000€ Bruto/año");
    }

    @Test
    void getOnBoardLocationSaysWhatKindOfRemote() {
        var json = tools.jackson.databind.json.JsonMapper.builder().build();
        assertThat(GetOnBoardClient.location(json.readTree("{\"remote\": true, \"remote_modality\": \"fully_remote\", \"countries\": [\"Remote\"]}")))
                .isEqualTo("Remote (worldwide)");
        assertThat(GetOnBoardClient.location(json.readTree("{\"remote\": true, \"remote_modality\": \"remote_local\", \"countries\": [\"Chile\"]}")))
                .isEqualTo("Remote (local, company's country) - Chile");
        assertThat(GetOnBoardClient.location(json.readTree("{\"remote\": false, \"countries\": [\"Spain\"]}"))).isEqualTo("Spain");
        assertThat(GetOnBoardClient.location(json.readTree("{\"remote\": false, \"countries\": []}"))).isNull();
    }

    @Test
    void datesFromTheApis() {
        assertThat(Dates.iso("2026-12-10T23:30:00Z")).hasToString("2026-12-11");
        assertThat(Dates.iso("2026-12-10")).hasToString("2026-12-10");
        assertThat(Dates.iso("nonsense")).isNull();
        assertThat(Dates.epochMillis(0)).isNull();
    }
}
