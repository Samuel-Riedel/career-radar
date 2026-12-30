package com.careerradar.analisis;

import java.util.EnumSet;
import java.util.Set;

import com.careerradar.dominio.Perfil;

/**
 * Qué categorías se procesan para cada usuario. La implementación lee la tabla
 * {@code categorias_usuario} (columna {@code activa}), así que activar o desactivar
 * una categoría desde el dashboard no requiere tocar Java.
 */
@FunctionalInterface
public interface CategoriasActivas {

    Set<Perfil> activas(int usuarioId);

    static CategoriasActivas fijas(Set<Perfil> activas) {
        Set<Perfil> copia = activas.isEmpty() ? EnumSet.noneOf(Perfil.class) : EnumSet.copyOf(activas);
        return usuarioId -> copia;
    }

    static CategoriasActivas todas() {
        return fijas(EnumSet.allOf(Perfil.class));
    }
}
