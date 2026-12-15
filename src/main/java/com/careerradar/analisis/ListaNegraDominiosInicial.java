package com.careerradar.analisis;

import java.util.List;

import org.springframework.stereotype.Component;

/**
 * Lista provisional hasta la Fase 3: los mismos dominios que db/schema.sql inserta
 * de inicio en {@code dominios_bloqueados}. Se sustituirá por la lectura de esa tabla.
 */
@Component
public class ListaNegraDominiosInicial implements ListaNegraDominios {

    static final List<String> INICIALES = List.of("jobleads.com", "trabajo.org");

    @Override
    public List<String> dominiosActivos() {
        return INICIALES;
    }
}
