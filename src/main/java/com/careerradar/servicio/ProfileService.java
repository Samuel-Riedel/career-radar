package com.careerradar.servicio;

import java.util.HashMap;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.careerradar.analisis.PerfilCandidato;
import com.careerradar.persistencia.PerfilCandidatoRepositorio;

/** "Mi perfil": what each user says about themselves. Saving it never recalculates the offers already stored. */
@Service
public class ProfileService {

    /** Same limit as habilidades_usuario.nombre in db/schema.sql. */
    private static final int MAX_SKILL_NAME = 60;

    private final PerfilCandidatoRepositorio profiles;

    public ProfileService(PerfilCandidatoRepositorio profiles) {
        this.profiles = profiles;
    }

    @Transactional(readOnly = true)
    public PerfilCandidato get(int userId) {
        return profiles.de(userId);
    }

    @Transactional
    public PerfilCandidato save(int userId, PerfilCandidato profile) {
        validate(profile);
        profiles.guardar(userId, profile);
        return profiles.de(userId);
    }

    private static void validate(PerfilCandidato profile) {
        if (profile.ciudad() != null && profile.ciudadNormalizada().isEmpty()) {
            throw new PeticionInvalida("No parece una ciudad: " + profile.ciudad());
        }
        // "geriatría" and "Geriatria" find the same offers: accepting both would count one skill twice.
        Map<String, String> seen = new HashMap<>();
        for (PerfilCandidato.Habilidad skill : profile.habilidades()) {
            if (skill.clave().isEmpty() || skill.nombre().length() > MAX_SKILL_NAME) {
                throw new PeticionInvalida("Habilidad no válida: " + skill.nombre());
            }
            String repeated = seen.putIfAbsent(skill.clave(), skill.nombre());
            if (repeated != null) {
                throw new PeticionInvalida("Habilidad repetida: " + repeated);
            }
        }
    }
}
