package com.careerradar;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;

import com.careerradar.api.BaseDatosDePrueba;
import com.careerradar.auth.UsuarioServicio;
import com.careerradar.cv.ComprobacionCvsAlArrancar;

@Import(BaseDatosDePrueba.class)
@SpringBootTest(properties = "career-radar.cvs.dir=target/cvs-de-prueba-inexistente")
@ExtendWith(OutputCaptureExtension.class)
class CareerRadarApplicationTest {

    @Autowired
    ComprobacionCvsAlArrancar comprobacion;

    @Autowired
    UsuarioServicio usuarios;

    /** The context has already started here, with no users and no CV folder. */
    @Test
    void arrancaAunqueFaltenCvsYLosRevisa(CapturedOutput output) {
        usuarios.crear("ana", "Ana", "clave-de-prueba-1", false);
        comprobacion.run(null);
        assertThat(output.getOut()).contains("ADVERTENCIA: CVs INCOMPLETOS (ana)").contains("La carpeta de CVs no existe");
    }
}
