package com.careerradar.servicio;

/** 404: el recurso pedido no existe. */
public class NoEncontrado extends RuntimeException {

    public NoEncontrado(String mensaje) {
        super(mensaje);
    }
}
