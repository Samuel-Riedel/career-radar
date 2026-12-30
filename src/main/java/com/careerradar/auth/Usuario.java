package com.careerradar.auth;

import java.time.LocalDateTime;

/**
 * A row of usuarios WITHOUT its hashes, so neither JSON nor toString() can ever leak them.
 * The password hash is only read through {@link UsuarioRepositorio#hashContrasena(int)}.
 */
public record Usuario(
        int id,
        String nombreUsuario,
        String nombreVisible,
        boolean esAdmin,
        boolean activo,
        LocalDateTime creadoEn,
        LocalDateTime ultimoAcceso,
        LocalDateTime tokenCreadoEn) {
}
