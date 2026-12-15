package com.careerradar.analisis;

import java.util.EnumSet;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.careerradar.dominio.Perfil;

/**
 * Provisional hasta la Fase 3: lo mismo que db/schema.sql inserta de inicio en
 * {@code categorias_config}. CALL_CENTER empieza desactivada porque aún no existe su CV.
 */
@Component
public class CategoriasActivasIniciales implements CategoriasActivas {

    @Override
    public Set<Perfil> activas() {
        return EnumSet.of(Perfil.DEV, Perfil.IT, Perfil.MOD_OPS);
    }
}
