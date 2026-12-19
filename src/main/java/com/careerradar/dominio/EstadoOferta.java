package com.careerradar.dominio;

/**
 * Estados del ciclo de vida de una oferta (columna ofertas.estado).
 * DESCARTADA: Samuel dropped the offer himself. RECHAZADA: the company turned him down.
 * CADUCADA: the offer or its web page no longer exists (closed, removed, 404).
 */
public enum EstadoOferta {
    DETECTADA, LISTA_PARA_REVISAR, APLICADA, PRUEBA_TECNICA, ENTREVISTA, OFERTA, CONTRATADO, DESCARTADA, RECHAZADA, CADUCADA
}
