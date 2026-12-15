package com.careerradar.persistencia;

import java.time.LocalDateTime;

public record HistorialEstado(long id, String estadoAnterior, String estadoNuevo, LocalDateTime cambiadoEn, String comentario) {
}
