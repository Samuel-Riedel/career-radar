package com.careerradar.auth;

import java.time.LocalDateTime;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.careerradar.servicio.CredencialesIncorrectas;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Sign in and out, and what each user does with their own account. */
@RestController
@RequestMapping("/api/auth")
class AuthControlador {

    // Password fields only carry @NotNull: the message of any other rule could log the rejected value.
    record Login(@NotBlank @Size(max = 100) String nombreUsuario, @NotNull String contrasena) {
    }

    record CambioClave(@NotNull String contrasenaActual, @NotNull String contrasenaNueva) {
    }

    record DatosBasicos(int id, String nombreUsuario, String nombreVisible, boolean esAdmin) {
    }

    record MiCuenta(int id, String nombreUsuario, String nombreVisible, boolean esAdmin, boolean tieneTokenApi,
            LocalDateTime tokenCreadoEn) {
    }

    record TokenNuevo(String token, LocalDateTime creadoEn) {
    }

    private final UsuarioServicio servicio;
    private final UsuarioRepositorio usuarios;
    private final ControlIntentosLogin intentos;
    private final CsrfTokenRepository csrfTokens;
    private final String cookieSesion;

    AuthControlador(UsuarioServicio servicio, UsuarioRepositorio usuarios, ControlIntentosLogin intentos,
            CsrfTokenRepository csrfTokens, @Value("${server.servlet.session.cookie.name}") String cookieSesion) {
        this.servicio = servicio;
        this.usuarios = usuarios;
        this.intentos = intentos;
        this.csrfTokens = csrfTokens;
        this.cookieSesion = cookieSesion;
    }

    @PostMapping("/login")
    DatosBasicos login(@Valid @RequestBody Login p, HttpServletRequest request, HttpServletResponse response) {
        String nombre = UsuarioServicio.normalizar(p.nombreUsuario());
        intentos.empezar(nombre, request.getRemoteAddr());
        UsuarioServicio.Acceso acceso = servicio.autenticar(nombre, p.contrasena()).orElseThrow(CredencialesIncorrectas::new);
        intentos.acierto(nombre, request.getRemoteAddr());

        acceso.sesion().guardar(request);
        // A new CSRF token too, like Spring's own login does.
        csrfTokens.saveToken(csrfTokens.generateToken(request), request, response);
        Usuario u = acceso.usuario();
        usuarios.registrarAcceso(u.id());
        return new DatosBasicos(u.id(), u.nombreUsuario(), u.nombreVisible(), u.esAdmin());
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(HttpServletRequest request, HttpServletResponse response) {
        SesionUsuario.cerrar(request);
        response.addHeader(HttpHeaders.SET_COOKIE,
                ResponseCookie.from(cookieSesion).path("/").httpOnly(true).sameSite("Lax").maxAge(0).build().toString());
    }

    @GetMapping("/me")
    MiCuenta me(@AuthenticationPrincipal Usuario u) {
        return new MiCuenta(u.id(), u.nombreUsuario(), u.nombreVisible(), u.esAdmin(), u.tokenCreadoEn() != null, u.tokenCreadoEn());
    }

    /** Wrong current passwords count as failed sign-ins: an open session must not help to guess the password. */
    @PostMapping("/cambiar-clave")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cambiarClave(@AuthenticationPrincipal Usuario u, @Valid @RequestBody CambioClave p, HttpServletRequest request) {
        UsuarioServicio.validarContrasena(p.contrasenaNueva());
        intentos.empezar(u.nombreUsuario(), request.getRemoteAddr());
        SesionUsuario nueva = servicio.cambiarContrasenaPropia(u, p.contrasenaActual(), p.contrasenaNueva());
        intentos.acierto(u.nombreUsuario(), request.getRemoteAddr());
        // Keep this browser signed in; the user's other sessions stop working.
        if (!AutenticacionFilter.traeToken(request)) {
            nueva.guardar(request);
        }
    }

    @PostMapping("/token")
    TokenNuevo generarToken(@AuthenticationPrincipal Usuario u) {
        String token = servicio.generarToken(u.id());
        return new TokenNuevo(token, usuarios.buscarPorId(u.id()).orElseThrow().tokenCreadoEn());
    }

    @DeleteMapping("/token")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revocarToken(@AuthenticationPrincipal Usuario u) {
        usuarios.revocarToken(u.id());
    }
}
