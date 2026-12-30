package com.careerradar.cv;

import java.nio.file.Path;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Where each user's CVs are: {@code <career-radar.cvs.dir>/<username>/}. Only reads; the folders are created by hand. */
@Component
public class CarpetasCvs {

    private final Path base;

    public CarpetasCvs(@Value("${career-radar.cvs.dir}") String base) {
        this.base = Path.of(base).toAbsolutePath().normalize();
    }

    public Path base() {
        return base;
    }

    /**
     * Usernames cannot contain "/" nor start with "." (chk_usuarios_nombre_formato), so this is a second
     * barrier: whatever the name is, the result is a folder directly inside the base one.
     */
    public Path de(String nombreUsuario) {
        Path carpeta = base.resolve(nombreUsuario).normalize();
        if (!carpeta.startsWith(base) || !base.equals(carpeta.getParent())) {
            throw new IllegalArgumentException("Not a valid CV folder name");
        }
        return carpeta;
    }
}
