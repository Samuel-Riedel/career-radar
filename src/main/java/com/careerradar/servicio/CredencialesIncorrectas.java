package com.careerradar.servicio;

/** 401: wrong username or password. The message never says which of the two. */
public class CredencialesIncorrectas extends RuntimeException {

    public CredencialesIncorrectas() {
        super("Usuario o contraseña incorrectos");
    }
}
