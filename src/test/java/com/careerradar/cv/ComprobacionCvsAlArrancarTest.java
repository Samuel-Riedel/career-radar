package com.careerradar.cv;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataAccessResourceFailureException;

import com.careerradar.auth.Usuario;
import com.careerradar.auth.UsuarioRepositorio;

@ExtendWith(OutputCaptureExtension.class)
class ComprobacionCvsAlArrancarTest {

    @TempDir
    Path base;

    private static Usuario user(int id, String name, boolean active) {
        return new Usuario(id, name, name, false, active, null, null, null);
    }

    private void run(Usuario... users) {
        new ComprobacionCvsAlArrancar(new CarpetasCvs(base.toString()), new UsuarioRepositorio(null) {
            @Override
            public List<Usuario> listarTodos() {
                if (users.length == 0) {
                    throw new DataAccessResourceFailureException("no database");
                }
                return List.of(users);
            }
        }).run(null);
    }

    @Test
    void checksTheFolderOfEachActiveUser(CapturedOutput output) throws Exception {
        for (CvEstatico cv : CvEstatico.values()) {
            Files.writeString(Files.createDirectories(base.resolve("ana")).resolve(cv.archivo()), "%PDF-1.7");
        }
        run(user(1, "samuel", true), user(2, "ana", true), user(3, "antigua", false));
        assertThat(output.getOut())
                .contains("ADVERTENCIA: CVs INCOMPLETOS (samuel)")
                .contains("CV_Dev_ES.pdf")
                .contains("CV_ModOps_EN.pdf")
                .contains("CVs OK de ana")
                .doesNotContain("antigua")
                .doesNotContain("fuera de la carpeta");
    }

    @Test
    void warnsAboutCvsLeftInTheBaseFolder(CapturedOutput output) throws Exception {
        Files.writeString(base.resolve("CV_IT_EN.pdf"), "%PDF-1.7");
        run(user(1, "samuel", true));
        assertThat(output.getOut()).contains("no se usan: CV_IT_EN.pdf");
    }

    @Test
    void withoutADatabaseTheApplicationStillStarts(CapturedOutput output) {
        run();
        assertThat(output.getOut()).contains("CVs no revisados");
    }

    @Test
    void aUserFolderIsAlwaysInsideTheBaseFolder() {
        CarpetasCvs folders = new CarpetasCvs(base.toString());
        assertThat(folders.de("ana.b-1")).isEqualTo(base.toAbsolutePath().normalize().resolve("ana.b-1"));
        for (String bad : new String[] {"..", ".", "", "../otro", "a/b", "/etc", "ana/../..", "a/.."}) {
            assertThatThrownBy(() -> folders.de(bad)).as(bad).isInstanceOf(IllegalArgumentException.class);
        }
    }
}
