package com.careerradar.auth;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Who makes the current request, as {@link AutenticacionFilter} found out from the session or the API token.
 * It is the only source of the usuario_id used in the queries: a request can never send or choose one.
 * Only for web requests; background work (the automatic search) takes the owner from the row it works on.
 */
@Component
public class UsuarioActual {

    public Usuario usuario() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a != null && a.getPrincipal() instanceof Usuario u) {
            return u;
        }
        // The security chain answers 401 before any controller runs, so this is a programming error.
        throw new IllegalStateException("No signed-in user in this thread");
    }

    public int id() {
        return usuario().id();
    }

    public String nombreUsuario() {
        return usuario().nombreUsuario();
    }
}
