package com.careerradar.auth;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.careerradar.servicio.Conflicto;
import com.careerradar.servicio.NoEncontrado;
import com.careerradar.servicio.PeticionInvalida;

/** Rules for users: name format, password length and never being left without an active admin. */
@Service
public class UsuarioServicio {

    public static final int MIN_CONTRASENA = 10;
    /** BCrypt only reads the first 72 bytes: anything longer is rejected instead of silently cut. */
    static final int MAX_BYTES_CONTRASENA = 72;

    /** Same rule as chk_usuarios_nombre_formato in db/schema.sql. */
    private static final Pattern NOMBRE_USUARIO = Pattern.compile("[a-z0-9][a-z0-9._-]{1,49}");

    private final UsuarioRepositorio usuarios;
    private final PasswordEncoder encoder;
    private final String hashDeRelleno;

    public UsuarioServicio(UsuarioRepositorio usuarios, PasswordEncoder encoder) {
        this.usuarios = usuarios;
        this.encoder = encoder;
        this.hashDeRelleno = encoder.encode(HashToken.generar());
    }

    public static void validarNombreUsuario(String nombre) {
        if (nombre == null || !NOMBRE_USUARIO.matcher(nombre).matches()) {
            throw new PeticionInvalida("Nombre de usuario no válido: usa de 2 a 50 caracteres, solo minúsculas sin acentos, "
                    + "números, punto, guion o guion bajo, y empieza por letra o número");
        }
    }

    public static void validarContrasena(String contrasena) {
        if (contrasena == null || contrasena.isBlank() || contrasena.length() < MIN_CONTRASENA) {
            throw new PeticionInvalida("La contraseña debe tener al menos " + MIN_CONTRASENA + " caracteres");
        }
        if (contrasena.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES_CONTRASENA) {
            throw new PeticionInvalida("La contraseña es demasiado larga (máximo " + MAX_BYTES_CONTRASENA + " bytes)");
        }
        // The terminal could not decode a character: the saved password would not be the one typed.
        if (contrasena.indexOf('\uFFFD') >= 0) {
            throw new PeticionInvalida("La contraseña tiene caracteres que el terminal no ha podido leer; prueba sin acentos ni ñ");
        }
    }

    public Usuario crear(String nombreUsuario, String nombreVisible, String contrasena, boolean esAdmin) {
        validarNombreUsuario(nombreUsuario);
        validarContrasena(contrasena);
        try {
            return usuarios.crear(nombreUsuario, nombreVisible.strip(), encoder.encode(contrasena), esAdmin);
        } catch (DuplicateKeyException e) {
            throw new Conflicto("Ya existe el usuario " + nombreUsuario);
        }
    }

    public void cambiarContrasena(int id, String contrasena) {
        validarContrasena(contrasena);
        if (!usuarios.cambiarContrasena(id, encoder.encode(contrasena))) {
            throw new NoEncontrado("No existe el usuario " + id);
        }
    }

    /** A correct sign-in: the user and the fingerprint their session will carry. */
    record Acceso(Usuario usuario, SesionUsuario sesion) {
    }

    /** Usernames are always lowercase: "Samuel " typed on a phone signs in as samuel. */
    static String normalizar(String nombreUsuario) {
        return nombreUsuario.strip().toLowerCase(Locale.ROOT);
    }

    /** Empty for an unknown user, a deactivated one or a wrong password, without saying which. */
    Optional<Acceso> autenticar(String nombreUsuario, String contrasena) {
        Optional<Usuario> usuario = usuarios.buscarPorNombreUsuario(normalizar(nombreUsuario));
        String hash = usuario.flatMap(u -> usuarios.hashContrasena(u.id())).orElse(hashDeRelleno);
        // Always hash something, so the response time does not reveal which usernames exist.
        boolean correcta = contrasena.getBytes(StandardCharsets.UTF_8).length <= MAX_BYTES_CONTRASENA
                && encoder.matches(contrasena, hash);
        return usuario.filter(u -> correcta && u.activo())
                .map(u -> new Acceso(u, SesionUsuario.de(u.id(), hash)));
    }

    /** The user changes their own password. Every other session of theirs stops working. */
    SesionUsuario cambiarContrasenaPropia(Usuario usuario, String actual, String nueva) {
        if (autenticar(usuario.nombreUsuario(), actual).isEmpty()) {
            throw new PeticionInvalida("La contraseña actual no es correcta");
        }
        cambiarContrasena(usuario.id(), nueva);
        return SesionUsuario.de(usuario.id(), usuarios.hashContrasena(usuario.id()).orElseThrow());
    }

    /** Creates the API token or replaces the previous one. This is the only time the token itself is available. */
    String generarToken(int id) {
        String token = HashToken.generar();
        usuarios.guardarHashToken(id, HashToken.sha256Hex(token));
        return token;
    }

    /** What an admin changes in a user; null = leave as it is. */
    public record Cambios(Boolean activo, String nombreVisible, Boolean esAdmin, String contrasenaNueva) {
    }

    /** All or nothing. Never leaves the application without an active admin. */
    @Transactional
    public Usuario actualizar(int id, Cambios c) {
        long adminsAntes = usuarios.contarAdminsActivos();
        if (usuarios.buscarPorId(id).isEmpty()) {
            throw new NoEncontrado("No existe el usuario " + id);
        }
        if (c.nombreVisible() != null) {
            if (c.nombreVisible().isBlank()) {
                throw new PeticionInvalida("El nombre visible no puede estar vacío");
            }
            usuarios.cambiarNombreVisible(id, c.nombreVisible().strip());
        }
        if (c.contrasenaNueva() != null) {
            cambiarContrasena(id, c.contrasenaNueva());
        }
        if (c.esAdmin() != null) {
            usuarios.cambiarEsAdmin(id, c.esAdmin());
        }
        if (c.activo() != null) {
            usuarios.cambiarEstadoActivo(id, c.activo());
            if (!c.activo()) {
                usuarios.revocarToken(id);
            }
        }
        // Throwing rolls everything back.
        if (adminsAntes > 0 && usuarios.contarAdminsActivos() == 0) {
            throw new Conflicto("Es el último administrador activo: no se puede desactivar ni quitarle el rol");
        }
        return usuarios.buscarPorId(id).orElseThrow();
    }
}
