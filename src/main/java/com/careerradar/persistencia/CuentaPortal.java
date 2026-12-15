package com.careerradar.persistencia;

import java.time.LocalDateTime;

/** Fila de cuentas_portales. No existe (ni existirá) ningún campo de contraseña. */
public record CuentaPortal(
        int id,
        String portal,
        String usuarioEmail,
        String metodoAcceso,
        String urlLogin,
        String referenciaGestorClaves,
        String notas,
        LocalDateTime actualizadoEn) {
}
