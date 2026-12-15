package com.careerradar.persistencia;

import java.time.LocalDateTime;

public record Categoria(String codigo, String nombreVisible, boolean activa, String cvEsDefault, String cvEnDefault,
        LocalDateTime actualizadoEn) {
}
