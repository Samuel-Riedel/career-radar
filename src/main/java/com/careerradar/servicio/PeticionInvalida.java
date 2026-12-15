package com.careerradar.servicio;

/** 400: datos de entrada incorrectos. */
public class PeticionInvalida extends RuntimeException {

    public PeticionInvalida(String mensaje) {
        super(mensaje);
    }
}
