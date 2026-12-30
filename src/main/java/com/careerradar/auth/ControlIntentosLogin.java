package com.careerradar.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.careerradar.servicio.DemasiadosIntentos;

/**
 * Stops password guessing: 5 failures in 15 minutes, for one username or from one address, lock that
 * username or address for 15 minutes. In memory: a restart clears it.
 * An attempt counts as failed from the start and is taken back if it succeeds, so many simultaneous
 * attempts cannot get past the limit. The methods are synchronized because each one changes two counters.
 */
@Component
class ControlIntentosLogin {

    static final int MAX_FALLOS = 5;
    static final Duration VENTANA = Duration.ofMinutes(15);
    static final Duration BLOQUEO = Duration.ofMinutes(15);

    private static final class Contador {
        final Deque<Instant> fallos = new ArrayDeque<>();
        Instant bloqueadoHasta;
    }

    private final Map<String, Contador> contadores = new HashMap<>();
    private final Clock clock;

    ControlIntentosLogin(Clock clock) {
        this.clock = clock;
    }

    /** Call before checking the password. */
    synchronized void empezar(String nombreUsuario, String ip) {
        Instant ahora = clock.instant();
        olvidarCaducados(ahora);
        for (String clave : new String[] {usuario(nombreUsuario), ip(ip)}) {
            Contador c = contadores.get(clave);
            if (c != null && c.bloqueadoHasta != null) {
                throw new DemasiadosIntentos(Duration.between(ahora, c.bloqueadoHasta));
            }
        }
        sumar(usuario(nombreUsuario), ahora);
        sumar(ip(ip), ahora);
    }

    /** The password was right: forgets the user's failures, and for the address only this attempt. */
    synchronized void acierto(String nombreUsuario, String ip) {
        contadores.remove(usuario(nombreUsuario));
        Contador c = contadores.get(ip(ip));
        if (c != null) {
            c.fallos.pollLast();
            c.bloqueadoHasta = null;
        }
    }

    /** A wrong API token only counts against the address: it does not say whose token it was meant to be. */
    synchronized void falloDeToken(String ip) {
        Instant ahora = clock.instant();
        olvidarCaducados(ahora);
        sumar(ip(ip), ahora);
    }

    private void sumar(String clave, Instant ahora) {
        Contador c = contadores.computeIfAbsent(clave, k -> new Contador());
        if (c.bloqueadoHasta != null) {
            return; // already locked: more failures do not make it longer
        }
        c.fallos.addLast(ahora);
        if (c.fallos.size() >= MAX_FALLOS) {
            c.bloqueadoHasta = ahora.plus(BLOQUEO);
        }
    }

    private void olvidarCaducados(Instant ahora) {
        contadores.values().removeIf(c -> {
            if (c.bloqueadoHasta != null) {
                return !c.bloqueadoHasta.isAfter(ahora);
            }
            c.fallos.removeIf(f -> !f.plus(VENTANA).isAfter(ahora));
            return c.fallos.isEmpty();
        });
    }

    private static String usuario(String nombre) {
        return "usuario:" + nombre;
    }

    private static String ip(String ip) {
        return "ip:" + ip;
    }
}
