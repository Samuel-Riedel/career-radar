package com.careerradar.cv;

import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

import com.careerradar.auth.Usuario;
import com.careerradar.auth.UsuarioRepositorio;

/**
 * Al arrancar, revisa los CVs de cada usuario activo y muestra una advertencia clara si falta alguno.
 * No detiene la aplicación: sin CVs se puede trabajar, pero no se pueden preparar candidaturas.
 */
@Component
public class ComprobacionCvsAlArrancar implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ComprobacionCvsAlArrancar.class);

    private final CarpetasCvs carpetas;
    private final UsuarioRepositorio usuarios;
    private final VerificadorCvs verificador = new VerificadorCvs();

    public ComprobacionCvsAlArrancar(CarpetasCvs carpetas, UsuarioRepositorio usuarios) {
        this.carpetas = carpetas;
        this.usuarios = usuarios;
    }

    @Override
    public void run(ApplicationArguments args) {
        List<Usuario> activos;
        try {
            activos = usuarios.listarTodos().stream().filter(Usuario::activo).toList();
        } catch (DataAccessException e) {
            // The application still starts: /api/health says DOWN until the database answers.
            log.warn("CVs no revisados: la base de datos no responde o falta aplicar db/schema.sql");
            return;
        }
        activos.forEach(this::revisar);
        // Before Phase 6.6 every CV was directly in the base folder: there they belong to nobody and are not used.
        List<String> sueltos = Arrays.stream(CvEstatico.values()).map(CvEstatico::archivo)
                .filter(archivo -> Files.exists(carpetas.base().resolve(archivo))).toList();
        if (!sueltos.isEmpty()) {
            log.warn("Hay CVs fuera de la carpeta de su usuario y no se usan: {}. Muévelos a {}/<usuario>/",
                    String.join(", ", sueltos), carpetas.base());
        }
    }

    private void revisar(Usuario usuario) {
        VerificadorCvs.Resultado resultado = verificador.verificar(carpetas.de(usuario.nombreUsuario()));
        if (resultado.todoCorrecto()) {
            log.info("CVs OK de {}: los {} PDFs estáticos están en {}", usuario.nombreUsuario(), CvEstatico.values().length,
                    resultado.carpeta());
            return;
        }
        StringBuilder aviso = new StringBuilder()
                .append("\n================ ADVERTENCIA: CVs INCOMPLETOS (").append(usuario.nombreUsuario()).append(") ================\n")
                .append("Carpeta revisada: ").append(resultado.carpeta()).append('\n');
        resultado.incidencias().forEach(i -> aviso.append("  - ").append(i.mensaje()).append('\n'));
        aviso.append("Coloca los PDFs exactos en esa carpeta (sin renombrarlos).\n")
                .append("Las ofertas que necesiten un CV ausente no podrán prepararse.\n")
                .append("==============================================================");
        log.warn(aviso.toString());
    }
}
