package com.careerradar.cv;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class VerificadorCvsTest {

    private final VerificadorCvs verificador = new VerificadorCvs();

    @TempDir
    Path carpeta;

    private void crearPdf(CvEstatico cv) throws IOException {
        Files.writeString(carpeta.resolve(cv.archivo()), "%PDF-1.7\n...");
    }

    @Test
    void conLosSeisPdfsTodoCorrecto() throws IOException {
        for (CvEstatico cv : CvEstatico.values()) {
            crearPdf(cv);
        }
        assertThat(verificador.verificar(carpeta).todoCorrecto()).isTrue();
    }

    @Test
    void carpetaVaciaReportaLosSeisQueFaltan() {
        var resultado = verificador.verificar(carpeta);
        assertThat(resultado.todoCorrecto()).isFalse();
        assertThat(resultado.cvsConProblema()).containsExactly(CvEstatico.values());
        assertThat(resultado.incidencias())
                .allSatisfy(i -> assertThat(i.problema()).isEqualTo(VerificadorCvs.Problema.FALTA));
    }

    @Test
    void detectaSoloElQueFalta() throws IOException {
        for (CvEstatico cv : CvEstatico.values()) {
            if (cv != CvEstatico.IT_EN) {
                crearPdf(cv);
            }
        }
        var resultado = verificador.verificar(carpeta);
        assertThat(resultado.cvsConProblema()).containsExactly(CvEstatico.IT_EN);
        assertThat(resultado.incidencias().getFirst().mensaje()).contains("Falta CV_IT_EN.pdf");
    }

    @Test
    void elNombreDebeSerExacto() throws IOException {
        for (CvEstatico cv : CvEstatico.values()) {
            crearPdf(cv);
        }
        Files.move(carpeta.resolve("CV_Dev_ES.pdf"), carpeta.resolve("cv_dev_es.pdf"));
        assertThat(verificador.verificar(carpeta).cvsConProblema()).containsExactly(CvEstatico.DEV_ES);
    }

    @Test
    void detectaArchivoVacioYArchivoQueNoEsPdf() throws IOException {
        for (CvEstatico cv : CvEstatico.values()) {
            crearPdf(cv);
        }
        Files.write(carpeta.resolve("CV_Dev_EN.pdf"), new byte[0]);
        Files.writeString(carpeta.resolve("CV_ModOps_ES.pdf"), "<html>no soy un pdf</html>");

        var resultado = verificador.verificar(carpeta);
        assertThat(resultado.incidencias())
                .extracting(VerificadorCvs.Incidencia::cv, VerificadorCvs.Incidencia::problema)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(CvEstatico.DEV_EN, VerificadorCvs.Problema.VACIO),
                        org.assertj.core.groups.Tuple.tuple(CvEstatico.MOD_OPS_ES, VerificadorCvs.Problema.NO_ES_PDF));
    }

    @Test
    void carpetaInexistente() {
        var resultado = verificador.verificar(carpeta.resolve("no-existe"));
        assertThat(resultado.incidencias().getFirst().problema())
                .isEqualTo(VerificadorCvs.Problema.CARPETA_NO_EXISTE);
        assertThat(resultado.cvsConProblema()).hasSize(CvEstatico.values().length);
    }

    @Test
    void noModificaLaCarpeta() throws IOException {
        verificador.verificar(carpeta);
        try (var contenido = Files.list(carpeta)) {
            assertThat(contenido).isEmpty();
        }
    }
}
