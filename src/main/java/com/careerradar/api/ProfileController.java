package com.careerradar.api;

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.careerradar.analisis.PerfilCandidato;
import com.careerradar.auth.UsuarioActual;
import com.careerradar.dominio.Idioma;
import com.careerradar.dominio.Perfil;
import com.careerradar.servicio.ProfileService;

import jakarta.validation.Valid;

/** The candidate profile of whoever is signed in. There is no way to ask for another user's, not even for an admin. */
@RestController
@RequestMapping("/api/perfil")
class ProfileController {

    /** @param vacio nothing filled in yet: the dashboard invites the user to do it */
    record ProfileView(BigDecimal salarioReferencia, String ciudad, Integer anosExperiencia, List<Idioma> idiomas,
            List<SkillView> habilidades, boolean vacio) {

        static ProfileView of(PerfilCandidato p) {
            return new ProfileView(p.salarioReferencia(), p.ciudad(), p.anosExperiencia(), p.idiomas().stream().sorted().toList(),
                    p.habilidades().stream().map(h -> new SkillView(h.nombre(), h.soloCategorias().stream().sorted().toList())).toList(),
                    p.equals(PerfilCandidato.VACIO));
        }
    }

    record SkillView(String nombre, List<Perfil> soloCategorias) {
    }

    private final ProfileService service;
    private final UsuarioActual user;

    ProfileController(ProfileService service, UsuarioActual user) {
        this.service = service;
        this.user = user;
    }

    @GetMapping
    ProfileView get() {
        return ProfileView.of(service.get(user.id()));
    }

    @PutMapping
    ProfileView save(@Valid @RequestBody Peticiones.CandidateProfile p) {
        List<PerfilCandidato.Habilidad> skills = p.habilidades().stream()
                .map(s -> new PerfilCandidato.Habilidad(s.nombre().strip().replaceAll("\\s+", " "),
                        s.soloCategorias() == null ? Set.of() : Set.copyOf(s.soloCategorias())))
                .toList();
        Set<Idioma> languages = EnumSet.noneOf(Idioma.class);
        languages.addAll(p.idiomas());
        return ProfileView.of(service.save(user.id(),
                new PerfilCandidato(p.salarioReferencia(), p.ciudad(), p.anosExperiencia(), languages, skills)));
    }
}
