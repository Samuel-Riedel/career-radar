package com.careerradar.api;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.careerradar.auth.UsuarioActual;
import com.careerradar.persistencia.CuentaPortal;
import com.careerradar.servicio.CuentaPortalServicio;

import jakarta.validation.Valid;

/** Directorio de cuentas de portales (sin contraseñas). No hay DELETE. */
@RestController
@RequestMapping("/api/cuentas-portales")
public class CuentaPortalControlador {

    private final CuentaPortalServicio servicio;
    private final UsuarioActual usuario;

    public CuentaPortalControlador(CuentaPortalServicio servicio, UsuarioActual usuario) {
        this.servicio = servicio;
        this.usuario = usuario;
    }

    @GetMapping
    public List<CuentaPortal> listar() {
        return servicio.listar(usuario.id());
    }

    @GetMapping("/{id}")
    public CuentaPortal buscar(@PathVariable int id) {
        return servicio.buscar(usuario.id(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CuentaPortal crear(@Valid @RequestBody Peticiones.CuentaPortal p) {
        return servicio.crear(usuario.id(), datos(p));
    }

    @PutMapping("/{id}")
    public CuentaPortal actualizar(@PathVariable int id, @Valid @RequestBody Peticiones.CuentaPortal p) {
        return servicio.actualizar(usuario.id(), id, datos(p));
    }

    private static CuentaPortalServicio.Datos datos(Peticiones.CuentaPortal p) {
        return new CuentaPortalServicio.Datos(p.portal(), p.usuarioEmail(), p.metodoAcceso().name(), p.urlLogin(),
                p.referenciaGestorClaves(), p.notas());
    }
}
