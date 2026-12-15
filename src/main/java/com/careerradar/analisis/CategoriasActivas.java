package com.careerradar.analisis;

import java.util.EnumSet;
import java.util.Set;

import com.careerradar.dominio.Perfil;

/**
 * Qué categorías se procesan. En la Fase 3 la implementación leerá la tabla
 * {@code categorias_config} (columna {@code activa}), así que activar o desactivar
 * una categoría desde el dashboard no requerirá tocar Java.
 */
@FunctionalInterface
public interface CategoriasActivas {

    Set<Perfil> activas();

    static CategoriasActivas fijas(Set<Perfil> activas) {
        Set<Perfil> copia = activas.isEmpty() ? EnumSet.noneOf(Perfil.class) : EnumSet.copyOf(activas);
        return () -> copia;
    }

    static CategoriasActivas todas() {
        return fijas(EnumSet.allOf(Perfil.class));
    }
}
