package com.careerradar.api;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.careerradar.auth.UsuarioActual;
import com.careerradar.dominio.Perfil;
import com.careerradar.persistencia.Categoria;
import com.careerradar.persistencia.DominioBloqueado;
import com.careerradar.servicio.ConfiguracionServicio;

import jakarta.validation.Valid;

/** Lista negra de dominios (common) y categorías activas (each user their own). Para "quitar" algo se desactiva; no hay DELETE. */
@RestController
public class ConfiguracionControlador {

    private final ConfiguracionServicio servicio;
    private final UsuarioActual usuario;

    public ConfiguracionControlador(ConfiguracionServicio servicio, UsuarioActual usuario) {
        this.servicio = servicio;
        this.usuario = usuario;
    }

    @GetMapping("/api/dominios-bloqueados")
    public List<DominioBloqueado> dominios() {
        return servicio.dominios();
    }

    @PostMapping("/api/dominios-bloqueados")
    @ResponseStatus(HttpStatus.CREATED)
    public DominioBloqueado bloquear(@Valid @RequestBody Peticiones.NuevoDominio p) {
        return servicio.bloquearDominio(p.dominio(), p.motivo());
    }

    @PatchMapping("/api/dominios-bloqueados/{id}")
    public DominioBloqueado actualizarDominio(@PathVariable int id, @Valid @RequestBody Peticiones.CambioDominio p) {
        return servicio.actualizarDominio(id, p.activo(), p.motivo());
    }

    @GetMapping("/api/categorias")
    public List<Categoria> categorias() {
        return servicio.categorias(usuario.id());
    }

    @PatchMapping("/api/categorias/{codigo}")
    public Categoria cambiarCategoria(@PathVariable Perfil codigo, @Valid @RequestBody Peticiones.CambioCategoria p) {
        return servicio.cambiarCategoria(usuario.id(), codigo, p.activa());
    }
}
