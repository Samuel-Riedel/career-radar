package com.careerradar.analisis;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.careerradar.analisis.ApplicationMatcher.Match;

class ApplicationMatcherTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Satispay | KYC Analyst | Satispay | KYC Analyst (Fincrime Operations) | SAME_JOB",
            "RAS Interim - RAS Tempo | AUXILIAR ADMINISTRATIVO/A | RAS Interim | Auxiliar administrativa (media jornada) | SAME_JOB",
            "Acme, S.L. | Técnico/a de Soporte IT - Barcelona (H/M) | ACME | Tecnico de soporte IT | SAME_JOB",
            "Satispay | KYB Analyst | Satispay | KYC Analyst | SAME_COMPANY",
            "Temps | Administrativo/a | TEMPS | Administrativo/a Recursos Humanos | SAME_COMPANY",
            "Jobleads | Junior Camunda Analyst (Remoto) | Infortec | Camunda Analyst Junior | POSSIBLE",
            "Empresa confidencial | Administrativo/a | Acme | Administrativo/a |",
            "Acme | KYC Analyst | Otra | KYC Analyst |"})
    void comparesOffers(String company, String title, String appliedCompany, String appliedTitle, Match expected) {
        assertThat(ApplicationMatcher.compare(company, title, appliedCompany, appliedTitle).orElse(null)).isEqualTo(expected);
    }
}
