package com.careerradar.dedup;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DeduplicacionTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "https://www.linkedin.com/jobs/view/123/?trk=abc&refId=x | https://www.linkedin.com/jobs/view/123",
            "HTTPS://WWW.InfoJobs.NET/oferta/1#detalle | https://www.infojobs.net/oferta/1",
            "https://empresa.com:443/careers/42?utm_source=li&utm_medium=x&id=7 | https://empresa.com/careers/42?id=7",
            "  https://empresa.com/  | https://empresa.com",
            "https://empresa.com:8443/x | https://empresa.com:8443/x"})
    void normalizaUrls(String original, String esperada) {
        assertThat(ClaveDeduplicacion.normalizarUrl(original)).isEqualTo(esperada);
    }

    @Test
    void conservaParametrosQueIdentificanLaOferta() {
        assertThat(ClaveDeduplicacion.normalizarUrl("https://x.com/job?id=1"))
                .isNotEqualTo(ClaveDeduplicacion.normalizarUrl("https://x.com/job?id=2"));
    }

    @Test
    void elHashIgnoraMayusculasYEspacios() {
        assertThat(ClaveDeduplicacion.hash("  ACME  S.L. ", "Backend\tJunior", "InfoJobs"))
                .isEqualTo(ClaveDeduplicacion.hash("acme s.l.", "backend junior", "infojobs"));
    }

    @Test
    void elHashDistingueOfertasDistintas() {
        assertThat(ClaveDeduplicacion.hash("Acme", "Backend Junior", "InfoJobs"))
                .isNotEqualTo(ClaveDeduplicacion.hash("Acme", "Backend Junior", "LinkedIn"))
                .isNotEqualTo(ClaveDeduplicacion.hash("Acme", "Frontend Junior", "InfoJobs"));
    }

    @Test
    void deduplicadorDetectaRepetidasPorUrlOPorHash() {
        Deduplicador d = new Deduplicador();
        assertThat(d.esNueva("https://x.com/1", "Acme", "Backend Junior", "InfoJobs")).isTrue();
        // Misma URL con parámetros de seguimiento.
        assertThat(d.esNueva("https://x.com/1?utm_source=a", "Otra", "Otro", "InfoJobs")).isFalse();
        // Otra URL, pero misma empresa + título + portal.
        assertThat(d.esNueva("https://x.com/2", " ACME ", "backend  junior", "infojobs")).isFalse();
        // Misma empresa y título en otro portal: es otra oferta.
        assertThat(d.esNueva("https://y.com/9", "Acme", "Backend Junior", "LinkedIn")).isTrue();
    }

    @Test
    void respetaLoQueYaExisteEnLaBase() {
        Deduplicador d = new Deduplicador();
        d.registrarExistente("https://x.com/1", ClaveDeduplicacion.hash("Acme", "Dev", "InfoJobs"));
        assertThat(d.esNueva("https://x.com/1/", "Z", "Z", "Z")).isFalse();
    }
}
