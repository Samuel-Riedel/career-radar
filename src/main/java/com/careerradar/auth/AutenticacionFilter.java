package com.careerradar.auth;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Finds out who makes each request: by API token (Authorization: Bearer cr_...) or by session cookie.
 * A request with a token never falls back to the cookie, because those requests skip the CSRF check.
 * Not a @Component: Spring Boot would also register it outside the security chain.
 */
class AutenticacionFilter extends OncePerRequestFilter {

    static final String ROL_ADMIN = "ADMIN";
    private static final String BEARER = "Bearer ";

    private final UsuarioRepositorio usuarios;
    private final ControlIntentosLogin intentos;
    private final RespuestaProblema problema;

    AutenticacionFilter(UsuarioRepositorio usuarios, ControlIntentosLogin intentos, RespuestaProblema problema) {
        this.usuarios = usuarios;
        this.intentos = intentos;
        this.problema = problema;
    }

    static boolean traeToken(HttpServletRequest request) {
        String cabecera = request.getHeader(HttpHeaders.AUTHORIZATION);
        return cabecera != null && cabecera.regionMatches(true, 0, BEARER, 0, BEARER.length());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (traeToken(request)) {
            String token = request.getHeader(HttpHeaders.AUTHORIZATION).substring(BEARER.length()).strip();
            Optional<Usuario> usuario = usuarios.buscarActivoPorHashToken(HashToken.sha256Hex(token));
            if (usuario.isEmpty()) {
                intentos.falloDeToken(request.getRemoteAddr());
                problema.escribir(response, HttpStatus.UNAUTHORIZED, "Token de API no válido o revocado");
                return;
            }
            usuarios.registrarAcceso(usuario.get().id());
            autenticar(usuario.get());
        } else {
            SesionUsuario sesion = SesionUsuario.leer(request);
            if (sesion != null) {
                usuarios.buscarPorSesion(sesion).ifPresentOrElse(AutenticacionFilter::autenticar,
                        () -> SesionUsuario.cerrar(request));
            }
        }
        chain.doFilter(request, response);
    }

    private static void autenticar(Usuario usuario) {
        List<SimpleGrantedAuthority> roles = usuario.esAdmin()
                ? List.of(new SimpleGrantedAuthority("ROLE_" + ROL_ADMIN)) : List.of();
        SecurityContext contexto = SecurityContextHolder.createEmptyContext();
        contexto.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(usuario, null, roles));
        SecurityContextHolder.setContext(contexto);
    }
}
