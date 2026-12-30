package com.careerradar.api;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.careerradar.auth.UsuarioActual;
import com.careerradar.analisis.OfertaEntrada;
import com.careerradar.dominio.EstadoOferta;
import com.careerradar.dominio.JobGroup;
import com.careerradar.dominio.Modalidad;
import com.careerradar.dominio.Nivel;
import com.careerradar.dominio.Perfil;
import com.careerradar.persistencia.FiltroCola;
import com.careerradar.persistencia.OfertaDetalle;
import com.careerradar.persistencia.OfertaRepositorio;
import com.careerradar.persistencia.OfertaResumen;
import com.careerradar.servicio.OfertaServicio;
import com.careerradar.servicio.ResultadoRegistro;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/** Ofertas: registro, cola de revisión, detalle y cambio de estado. No hay DELETE. */
@RestController
@RequestMapping("/api/ofertas")
@Validated
public class OfertaControlador {

    private final OfertaServicio servicio;
    private final UsuarioActual usuario;

    public OfertaControlador(OfertaServicio servicio, UsuarioActual usuario) {
        this.servicio = servicio;
        this.usuario = usuario;
    }

    /** 201 si se crea; 200 si ya existía (DUPLICADA) o no pasa los filtros (EXCLUIDA). */
    @PostMapping
    public ResponseEntity<ResultadoRegistro> registrar(@Valid @RequestBody Peticiones.RegistroOferta p) {
        ResultadoRegistro r = servicio.registrar(usuario.id(),
                new OfertaEntrada(p.url(), p.portalOrigen(), p.empresa(), p.titulo(), p.descripcion(), p.ubicacion()),
                new OfertaRepositorio.DatosEnvio(p.canalEnvio().name(), p.urlAplicacion(), p.cuentaPortalId(),
                        p.fechaPublicacion()));
        HttpStatus status = r.resultado() == ResultadoRegistro.Tipo.CREADA ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(r);
    }

    @GetMapping("/cola")
    public List<OfertaResumen> cola(
            @RequestParam(name = "estado", defaultValue = "DETECTADA,LISTA_PARA_REVISAR") List<EstadoOferta> estados,
            @RequestParam(required = false) Perfil perfil,
            @RequestParam(defaultValue = "INCLUIR") FiltroCola.VentasEnFrio ventasEnFrio,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100) int scoreMinimo,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int limite,
            // Level filter, e.g. nivel=JUNIOR,ENTRY_LEVEL,NO_ESPECIFICADO hides MID and SENIOR. Absent = every level.
            @RequestParam(name = "nivel", required = false) List<Nivel> levels,
            @RequestParam(name = "modalidad", required = false) List<Modalidad> modalities,
            @RequestParam(name = "texto", required = false) @Size(max = 200) String text,
            @RequestParam(name = "orden", defaultValue = "SCORE_DESC") FiltroCola.Sort sort,
            // Offers from Samuel's daily sheet: INCLUDE, EXCLUDE (hide them) or ONLY.
            @RequestParam(name = "hoja", defaultValue = "INCLUDE") FiltroCola.Sheet sheet,
            // Kind of job read from the title, across categories, e.g. puesto=FRAUD,KYC. Absent = every offer.
            @RequestParam(name = "puesto", required = false) List<JobGroup> jobGroups) {
        return servicio.cola(usuario.id(), new FiltroCola(estados, perfil, ventasEnFrio, scoreMinimo, limite, levels, modalities, text, sort,
                sheet, jobGroups));
    }

    @GetMapping("/{id}")
    public OfertaDetalle detalle(@PathVariable long id) {
        return servicio.detalle(usuario.id(), id);
    }

    @PatchMapping("/{id}/estado")
    public OfertaDetalle cambiarEstado(@PathVariable long id, @Valid @RequestBody Peticiones.CambioEstado p) {
        return servicio.cambiarEstado(usuario.id(), id, p.estado(), p.comentario(), p.motivoDescarte());
    }
}
