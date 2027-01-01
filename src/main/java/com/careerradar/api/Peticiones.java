package com.careerradar.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.careerradar.dominio.CanalEnvio;
import com.careerradar.dominio.EstadoOferta;
import com.careerradar.dominio.Idioma;
import com.careerradar.dominio.MetodoAcceso;
import com.careerradar.dominio.Perfil;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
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

    /**
     * PUT /api/perfil: the whole profile. A null or blank field means "not said" (it scores neutral). The two
     * lists are required, even if empty, so that an incomplete request never wipes the skills by accident.
     */
    public record CandidateProfile(
            @DecimalMin("1") @Digits(integer = 8, fraction = 2) BigDecimal salarioReferencia,
            @Size(max = 100) String ciudad,
            @Min(0) @Max(60) Integer anosExperiencia,
            @NotNull List<@NotNull Idioma> idiomas,
            @NotNull @Size(max = 100) List<@NotNull @Valid Skill> habilidades) {
    }

    /** @param soloCategorias categories where it counts; null or empty = all of them */
    public record Skill(@NotBlank @Size(max = 60) String nombre, List<@NotNull Perfil> soloCategorias) {
    }
}
