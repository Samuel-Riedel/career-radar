package com.careerradar.persistencia;

import java.time.LocalDateTime;

public record DominioBloqueado(int id, String dominio, String motivo, boolean activo, LocalDateTime creadoEn,
        LocalDateTime actualizadoEn) {
}
