package com.careerradar.auth;

import java.io.Serializable;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

/**
 * What an HTTP session remembers: who signed in and a fingerprint of their password hash.
 * The user is read again on every request, so deactivating them, changing their role or changing
 * their password (also with --cambiar-clave, which runs in another process) takes effect at once.
 */
record SesionUsuario(int usuarioId, String huellaContrasena) implements Serializable {

    private static final String ATRIBUTO = SesionUsuario.class.getName();

    static SesionUsuario de(int usuarioId, String hashContrasena) {
        return new SesionUsuario(usuarioId, HashToken.sha256Hex(hashContrasena));
    }

    /** Null when nobody has signed in with this browser. */
    static SesionUsuario leer(HttpServletRequest request) {
        HttpSession http = request.getSession(false);
        return http == null ? null : (SesionUsuario) http.getAttribute(ATRIBUTO);
    }

    /** Saves it under a new session id, so an id known from before signing in is worthless (session fixation). */
    void guardar(HttpServletRequest request) {
        request.getSession(true);
        request.changeSessionId();
        request.getSession().setAttribute(ATRIBUTO, this);
    }

    static void cerrar(HttpServletRequest request) {
        HttpSession http = request.getSession(false);
        if (http != null) {
            http.invalidate();
        }
    }
}
