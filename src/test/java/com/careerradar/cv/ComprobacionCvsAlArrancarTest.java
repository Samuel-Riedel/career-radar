package com.careerradar.cv;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class ComprobacionCvsAlArrancarTest {

    @Test
    void muestraAdvertenciaClaraSiFaltanCvs(CapturedOutput salida) {
        var comprobacion = new ComprobacionCvsAlArrancar(Path.of("target/sin-cvs-" + System.nanoTime()).toString());
        comprobacion.run(null);

        assertThat(comprobacion.ultimoResultado().todoCorrecto()).isFalse();
        assertThat(salida.getOut())
                .contains("ADVERTENCIA: CVs INCOMPLETOS")
                .contains("CV_Dev_ES.pdf")
                .contains("CV_ModOps_EN.pdf");
    }
}
