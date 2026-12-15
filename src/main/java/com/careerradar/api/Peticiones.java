package com.careerradar.api;

import java.time.LocalDate;

import com.careerradar.dominio.CanalEnvio;
import com.careerradar.dominio.EstadoOferta;
import com.careerradar.dominio.MetodoAcceso;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * Cuerpos JSON que acepta la API. Cualquier campo desconocido (por ejemplo "password")
 * se rechaza con 400 (spring.jackson.deserialization.fail-on-unknown-properties=true).
 */
public final class Peticiones {

    private Peticiones() {
    }

    /** POST /api/ofertas */
    public record RegistroOferta(
            @NotBlank @Pattern(regexp = "(?i)^https?://.+", message = "debe empezar por http:// o https://") String url,
            @NotBlank @Size(max = 100) String portalOrigen,
            @NotBlank @Size(max = 255) String empresa,
            @NotBlank @Size(max = 255) String titulo,
            @Size(max = 100_000) String descripcion,
            @Size(max = 255) String ubicacion,
            @NotNull CanalEnvio canalEnvio,
            @Pattern(regexp = "(?i)^(https?://|mailto:).+", message = "debe ser una URL http(s) o mailto:") String urlAplicacion,
            @Positive Integer cuentaPortalId,
            LocalDate fechaPublicacion) {
    }

    /** PATCH /api/ofertas/{id}/estado */
    public record CambioEstado(
            @NotNull EstadoOferta estado,
            @Size(max = 2000) String comentario,
            @Size(max = 2000) String motivoDescarte) {
    }

    /** POST y PUT /api/cuentas-portales. Sin contraseña: solo dónde está guardada. */
    public record CuentaPortal(
            @NotBlank @Size(max = 100) String portal,
            @NotBlank @Email @Size(max = 255) String usuarioEmail,
            @NotNull MetodoAcceso metodoAcceso,
            @NotBlank @Pattern(regexp = "(?i)^https?://.+", message = "debe empezar por http:// o https://") String urlLogin,
            @NotBlank @Size(max = 255) String referenciaGestorClaves,
            @Size(max = 2000) String notas) {
    }

    /** POST /api/dominios-bloqueados */
    public record NuevoDominio(@NotBlank @Size(max = 300) String dominio, @Size(max = 500) String motivo) {
    }

    /** PATCH /api/dominios-bloqueados/{id} */
    public record CambioDominio(Boolean activo, @Size(max = 500) String motivo) {
    }

    /** PATCH /api/categorias/{codigo} */
    public record CambioCategoria(@NotNull Boolean activa) {
    }
}
