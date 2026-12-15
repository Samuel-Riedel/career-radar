package com.careerradar;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import com.careerradar.api.BaseDatosDePrueba;
import com.careerradar.cv.ComprobacionCvsAlArrancar;
import com.careerradar.cv.CvEstatico;

@Import(BaseDatosDePrueba.class)
@SpringBootTest(properties = "career-radar.cvs.dir=target/cvs-de-prueba-inexistente")
class CareerRadarApplicationTest {

    @Autowired
    ComprobacionCvsAlArrancar comprobacion;

    @Test
    void arrancaAunqueFaltenCvsYLosRevisa() {
        assertThat(comprobacion.ultimoResultado()).isNotNull();
        assertThat(comprobacion.ultimoResultado().cvsConProblema()).hasSize(CvEstatico.values().length);
    }
}
