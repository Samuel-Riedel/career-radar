package com.careerradar.servicio;

import java.time.Duration;

/** 429: too many failed sign-ins; locked for a while. */
public class DemasiadosIntentos extends RuntimeException {

    private final Duration espera;

    public DemasiadosIntentos(Duration espera) {
        super("Demasiados intentos fallidos. Vuelve a probar en " + minutos(espera));
        this.espera = espera;
    }

    private static String minutos(Duration espera) {
        long minutos = Math.max(1, (espera.toSeconds() + 59) / 60);
        return minutos == 1 ? "1 minuto" : minutos + " minutos";
    }

    public Duration espera() {
        return espera;
    }
}
