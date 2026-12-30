package com.careerradar.auth;

import java.io.BufferedReader;
import java.io.Console;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.NestedExceptionUtils;

import com.careerradar.CareerRadarApplication;
import com.careerradar.servicio.Conflicto;
import com.careerradar.servicio.NoEncontrado;
import com.careerradar.servicio.PeticionInvalida;

/**
 * One-off commands, run on the server next to the application that is already running:
 * <pre>
 *   docker exec -it career-radar java -jar /app/app.jar --crear-admin=samuel
 *   docker exec -it career-radar java -jar /app/app.jar --cambiar-clave=samuel
 * </pre>
 * The password is typed (twice) in the terminal: never an argument or an environment variable,
 * which would stay in the shell history or in "docker inspect".
 */
public final class AdminCli {

    static final String CREAR_ADMIN = "--crear-admin";
    static final String CAMBIAR_CLAVE = "--cambiar-clave";

    /** Asks for a hidden line; null when there is no more input. */
    @FunctionalInterface
    interface LectorClave {
        String leer(String pregunta) throws IOException;
    }

    private final UsuarioRepositorio usuarios;
    private final UsuarioServicio servicio;
    private final LectorClave lector;
    private final PrintStream salida;

    AdminCli(UsuarioRepositorio usuarios, UsuarioServicio servicio, LectorClave lector, PrintStream salida) {
        this.usuarios = usuarios;
        this.servicio = servicio;
        this.lector = lector;
        this.salida = salida;
    }

    /** True also without "=name", so a mistyped command shows its error instead of starting a second server. */
    public static boolean esComando(String[] args) {
        return Arrays.stream(args).anyMatch(AdminCli::esOpcion);
    }

    private static boolean esOpcion(String arg) {
        return Stream.of(CREAR_ADMIN, CAMBIAR_CLAVE).anyMatch(o -> arg.equals(o) || arg.startsWith(o + "="));
    }

    /** Runs the command and returns the exit code of the process. */
    public static int ejecutar(String[] args) {
        try (ConfigurableApplicationContext contexto = abrirContexto(args)) {
            return new AdminCli(contexto.getBean(UsuarioRepositorio.class), contexto.getBean(UsuarioServicio.class),
                    lectorDelTerminal(), System.out).run(args);
        }
    }

    /**
     * Same beans as the application, but without a web server (port 8095 is already in use by the main process)
     * and without the search scheduler. The switches go as command-line arguments because they must win over
     * the container's environment (CAREER_RADAR_SEARCH_ENABLED=true).
     */
    static ConfigurableApplicationContext abrirContexto(String[] args) {
        String[] todos = Stream.concat(Arrays.stream(args),
                Stream.of("--career-radar.search.enabled=false", "--logging.level.root=ERROR")).toArray(String[]::new);
        return new SpringApplicationBuilder(CareerRadarApplication.class)
                .web(WebApplicationType.NONE)
                .bannerMode(Banner.Mode.OFF)
                .run(todos);
    }

    int run(String[] args) {
        try {
            List<String> opciones = Arrays.stream(args).filter(AdminCli::esOpcion).toList();
            if (opciones.size() != 1 || !opciones.getFirst().contains("=")) {
                throw new PeticionInvalida("Uso: " + CREAR_ADMIN + "=<usuario>  o  " + CAMBIAR_CLAVE + "=<usuario> (solo uno)");
            }
            String[] partes = opciones.getFirst().split("=", 2);
            String nombre = partes[1];
            UsuarioServicio.validarNombreUsuario(nombre);
            if (partes[0].equals(CREAR_ADMIN)) {
                crearAdmin(nombre);
            } else {
                cambiarClave(nombre);
            }
            return 0;
        } catch (PeticionInvalida | Conflicto | NoEncontrado e) {
            salida.println("Error: " + e.getMessage());
        } catch (IOException e) {
            salida.println("Error: no se pudo leer la contraseña");
        } catch (RuntimeException e) {
            // First line only: PostgreSQL puts the whole row (with its hash) in the "Detail" line.
            String mensaje = String.valueOf(NestedExceptionUtils.getMostSpecificCause(e).getMessage());
            salida.println("Error: " + mensaje.lines().findFirst().orElse("desconocido"));
        }
        salida.println("No se ha cambiado nada.");
        return 1;
    }

    private void crearAdmin(String nombre) throws IOException {
        if (usuarios.buscarPorNombreUsuario(nombre).isPresent()) {
            throw new Conflicto("Ya existe el usuario " + nombre + ". Para cambiar su contraseña usa " + CAMBIAR_CLAVE + "=" + nombre);
        }
        String visible = Character.toUpperCase(nombre.charAt(0)) + nombre.substring(1);
        servicio.crear(nombre, visible, pedirClave(), true);
        salida.println("Administrador creado: " + nombre);
    }

    private void cambiarClave(String nombre) throws IOException {
        Optional<Usuario> usuario = usuarios.buscarPorNombreUsuario(nombre);
        if (usuario.isEmpty()) {
            throw new NoEncontrado("No existe el usuario " + nombre);
        }
        servicio.cambiarContrasena(usuario.get().id(), pedirClave());
        salida.println("Contraseña cambiada: " + nombre);
        if (!usuario.get().activo()) {
            salida.println("Aviso: este usuario está desactivado y seguirá sin poder entrar.");
        }
    }

    private String pedirClave() throws IOException {
        String clave = lector.leer("Contraseña (mínimo " + UsuarioServicio.MIN_CONTRASENA + " caracteres, no se ve al escribir): ");
        UsuarioServicio.validarContrasena(clave);
        if (!clave.equals(lector.leer("Repite la contraseña: "))) {
            throw new PeticionInvalida("Las contraseñas no coinciden");
        }
        return clave;
    }

    private static LectorClave lectorDelTerminal() {
        Console consola = System.console();
        if (consola != null) {
            return pregunta -> {
                char[] clave = consola.readPassword("%s", pregunta);
                return clave == null ? null : new String(clave);
            };
        }
        System.err.println("Aviso: no hay terminal interactivo; se lee la contraseña y su repetición de la entrada estándar.");
        System.err.println("Si la vas a escribir a mano se verá en pantalla: cancela con Ctrl+C y usa docker exec -it.");
        BufferedReader entrada = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        return pregunta -> entrada.readLine();
    }
}
