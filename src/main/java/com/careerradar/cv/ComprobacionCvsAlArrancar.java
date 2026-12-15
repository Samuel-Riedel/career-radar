package com.careerradar.cv;

import java.nio.file.Path;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Al arrancar, revisa los CVs y muestra una advertencia clara si falta alguno.
 * No detiene la aplicación: sin CVs se puede trabajar, pero no se asignarán
 * ofertas a un PDF que no existe (eso lo controlarán las fases siguientes).
 */
@Component
public class ComprobacionCvsAlArrancar implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ComprobacionCvsAlArrancar.class);

    private final Path carpetaCvs;
    private final VerificadorCvs verificador = new VerificadorCvs();
    private VerificadorCvs.Resultado ultimoResultado;

    public ComprobacionCvsAlArrancar(@Value("${career-radar.cvs.dir}") String carpetaCvs) {
        this.carpetaCvs = Path.of(carpetaCvs);
    }

    @Override
    public void run(ApplicationArguments args) {
        ultimoResultado = verificador.verificar(carpetaCvs);

        if (ultimoResultado.todoCorrecto()) {
            log.info("CVs OK: los {} PDFs estáticos están en {}", CvEstatico.values().length, ultimoResultado.carpeta());
            return;
        }

        StringBuilder aviso = new StringBuilder()
                .append("\n================ ADVERTENCIA: CVs INCOMPLETOS ================\n")
                .append("Carpeta revisada: ").append(ultimoResultado.carpeta()).append('\n');
        ultimoResultado.incidencias().forEach(i -> aviso.append("  - ").append(i.mensaje()).append('\n'));
        aviso.append("Coloca los PDFs exactos en esa carpeta (sin renombrarlos) y reinicia.\n")
                .append("Las ofertas que necesiten un CV ausente no podrán prepararse.\n")
                .append("==============================================================");
        log.warn(aviso.toString());
    }

    public VerificadorCvs.Resultado ultimoResultado() {
        return ultimoResultado;
    }
}
