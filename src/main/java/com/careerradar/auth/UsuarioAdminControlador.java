package com.careerradar.auth;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** User management, admins only (see SecurityConfig). There is no DELETE: a user is deactivated. */
@RestController
@RequestMapping("/api/usuarios")
class UsuarioAdminControlador {

    record NuevoUsuario(@NotNull String nombreUsuario, @NotBlank @Size(max = 100) String nombreVisible,
            @NotNull String contrasenaInicial, boolean esAdmin) {
    }

    record CambioUsuario(Boolean activo, @Size(max = 100) String nombreVisible, Boolean esAdmin, String contrasenaNueva) {
    }

    private final UsuarioServicio servicio;
    private final UsuarioRepositorio usuarios;

    UsuarioAdminControlador(UsuarioServicio servicio, UsuarioRepositorio usuarios) {
        this.servicio = servicio;
        this.usuarios = usuarios;
    }

    @GetMapping
    List<Usuario> listar() {
        return usuarios.listarTodos();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Usuario crear(@Valid @RequestBody NuevoUsuario p) {
        return servicio.crear(p.nombreUsuario(), p.nombreVisible(), p.contrasenaInicial(), p.esAdmin());
    }

    @PatchMapping("/{id}")
    Usuario actualizar(@PathVariable int id, @Valid @RequestBody CambioUsuario p) {
        return servicio.actualizar(id, new UsuarioServicio.Cambios(p.activo(), p.nombreVisible(), p.esAdmin(), p.contrasenaNueva()));
    }
}
