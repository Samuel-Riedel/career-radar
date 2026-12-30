package com.careerradar.servicio;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.careerradar.analisis.AnalizadorOfertas;
import com.careerradar.analisis.ApplicationMatcher;
import com.careerradar.analisis.CalculadoraCompatibilidad;
import com.careerradar.analisis.OfertaAnalizada;
import com.careerradar.analisis.OfertaEntrada;
import com.careerradar.analisis.ResultadoAnalisis;
import com.careerradar.dominio.EstadoOferta;
import com.careerradar.persistencia.CuentaPortalRepositorio;
import com.careerradar.persistencia.FiltroCola;
import com.careerradar.persistencia.HistorialRepositorio;
import com.careerradar.persistencia.OfertaDetalle;
import com.careerradar.persistencia.OfertaRepositorio;
import com.careerradar.persistencia.OfertaResumen;
import com.careerradar.persistencia.PreviousApplication;

/**
 * Registro idempotente, cola de revisión y cambios de estado.
 * Nunca envía nada fuera: APLICADA solo deja constancia de que TÚ has aplicado.
 */
@Service
public class OfertaServicio {

    private final AnalizadorOfertas analizador;
    private final OfertaRepositorio ofertas;
    private final HistorialRepositorio historial;
    private final CuentaPortalRepositorio cuentas;

    public OfertaServicio(AnalizadorOfertas analizador, OfertaRepositorio ofertas, HistorialRepositorio historial,
            CuentaPortalRepositorio cuentas) {
        this.analizador = analizador;
        this.ofertas = ofertas;
        this.historial = historial;
        this.cuentas = cuentas;
    }

    @Transactional
    public ResultadoRegistro registrar(int usuarioId, OfertaEntrada entrada, OfertaRepositorio.DatosEnvio envio) {
        return registrar(usuarioId, entrada, envio, null);
    }

    /** Same, with a category suggested by Samuel's sheet (see {@link AnalizadorOfertas.CategoryHint}). */
    @Transactional
    public ResultadoRegistro registrar(int usuarioId, OfertaEntrada entrada, OfertaRepositorio.DatosEnvio envio,
            AnalizadorOfertas.CategoryHint hint) {
        if (envio.cuentaPortalId() != null && !cuentas.existe(usuarioId, envio.cuentaPortalId())) {
            throw new PeticionInvalida("No existe la cuenta de portal " + envio.cuentaPortalId());
        }

        ResultadoAnalisis analisis = analizador.analizar(usuarioId, entrada, hint);
        if (analisis.excluida()) {
            return new ResultadoRegistro(ResultadoRegistro.Tipo.EXCLUIDA, null, null, null, null, analisis.motivosExclusion());
        }
        OfertaAnalizada a = analisis.oferta().orElseThrow();

        Optional<Long> existente = ofertas.buscarDuplicado(usuarioId, a.urlNormalizada(), a.hashDedup());
        if (existente.isPresent()) {
            return duplicada(existente.get());
        }
        Optional<Long> id = ofertas.insertar(usuarioId, a, envio);
        if (id.isEmpty()) {
            // Otra petición la guardó entre la búsqueda y el INSERT.
            return duplicada(ofertas.buscarDuplicado(usuarioId, a.urlNormalizada(), a.hashDedup()).orElseThrow());
        }
        historial.registrar(usuarioId, id.get(), null, a.estado(), (envio.fromSheet() ? "Importada de tu hoja" : "Alta automática")
                + " con puntuación " + a.score());
        return new ResultadoRegistro(ResultadoRegistro.Tipo.CREADA, id.get(), a.estado().name(), a.score(),
                a.esVentaEnFrio(), List.of());
    }

    private static ResultadoRegistro duplicada(long id) {
        return new ResultadoRegistro(ResultadoRegistro.Tipo.DUPLICADA, id, null, null, null,
                List.of("Ya registrada (misma URL o misma empresa + título + portal): no se modifica"));
    }

    public List<OfertaResumen> cola(int usuarioId, FiltroCola filtro) {
        List<PreviousApplication> applications = ofertas.applications(usuarioId);
        return ofertas.cola(usuarioId, filtro).stream().map(o -> withPrevious(o, applications)).toList();
    }

    /** Adds the applications that look like this offer, so the user does not apply twice. Only a warning: nothing is blocked. */
    private static OfertaResumen withPrevious(OfertaResumen o, List<PreviousApplication> applications) {
        return o.withPreviousApplications(applications.stream().filter(p -> p.id() != o.id())
                .flatMap(p -> ApplicationMatcher.compare(o.empresa(), o.tituloPuesto(), p.empresa(), p.tituloPuesto()).map(p::as).stream())
                .sorted(Comparator.comparing(PreviousApplication::coincidencia)).toList());
    }

    public OfertaDetalle detalle(int usuarioId, long id) {
        return ofertas.detalle(usuarioId, id, historial.deOferta(usuarioId, id))
                .map(d -> d.withResumen(withPrevious(d.resumen(), ofertas.applications(usuarioId))))
                .orElseThrow(() -> new NoEncontrado("No existe la oferta " + id));
    }

    /** Cambia el estado y deja la fila correspondiente en historial_estados, todo o nada. */
    @Transactional
    public OfertaDetalle cambiarEstado(int usuarioId, long id, EstadoOferta nuevo, String comentario, String motivoDescarte) {
        var actual = ofertas.bloquearParaCambio(usuarioId, id).orElseThrow(() -> new NoEncontrado("No existe la oferta " + id));
        if (actual.estado() == nuevo) {
            throw new Conflicto("La oferta " + id + " ya está en " + nuevo);
        }
        if (nuevo == EstadoOferta.LISTA_PARA_REVISAR && actual.score() < CalculadoraCompatibilidad.UMBRAL_REVISION) {
            throw new Conflicto("LISTA_PARA_REVISAR requiere puntuación >= " + CalculadoraCompatibilidad.UMBRAL_REVISION
                    + " (esta tiene " + actual.score() + ")");
        }
        if (motivoDescarte != null && nuevo != EstadoOferta.DESCARTADA && nuevo != EstadoOferta.RECHAZADA) {
            throw new PeticionInvalida("motivoDescarte solo se usa al pasar a DESCARTADA o RECHAZADA");
        }
        ofertas.cambiarEstado(usuarioId, id, nuevo, motivoDescarte);
        historial.registrar(usuarioId, id, actual.estado(), nuevo, comentario);
        return detalle(usuarioId, id);
    }
}
