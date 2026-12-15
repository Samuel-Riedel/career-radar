package com.careerradar.dominio;

/**
 * Estados del ciclo de vida de una oferta (columna ofertas.estado).
 * CADUCADA: the offer or its web page no longer exists (closed, removed, 404).
 */
public enum EstadoOferta {
    DETECTADA, LISTA_PARA_REVISAR, APLICADA, PRUEBA_TECNICA, ENTREVISTA, OFERTA, CONTRATADO, DESCARTADA, CADUCADA
}
