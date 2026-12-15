package com.careerradar.servicio;

/** 409: la petición es válida pero choca con el estado actual. */
public class Conflicto extends RuntimeException {

    public Conflicto(String mensaje) {
        super(mensaje);
    }
}
