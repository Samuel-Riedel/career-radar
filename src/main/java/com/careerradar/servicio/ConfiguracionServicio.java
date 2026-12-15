package com.careerradar.servicio;

import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import com.careerradar.cv.CvEstatico;
import com.careerradar.cv.VerificadorCvs;
import com.careerradar.dominio.Perfil;
import com.careerradar.persistencia.Categoria;
import com.careerradar.persistencia.CategoriaRepositorio;
import com.careerradar.persistencia.DominioBloqueado;
import com.careerradar.persistencia.DominioBloqueadoRepositorio;

/** Lista negra de dominios y categorías activas: lo que se configura desde el dashboard. */
@Service
public class ConfiguracionServicio {

    private final DominioBloqueadoRepositorio dominios;
    private final CategoriaRepositorio categorias;
    private final Path carpetaCvs;
    private final VerificadorCvs verificador = new VerificadorCvs();

    public ConfiguracionServicio(DominioBloqueadoRepositorio dominios, CategoriaRepositorio categorias,
            @Value("${career-radar.cvs.dir}") String carpetaCvs) {
        this.dominios = dominios;
        this.categorias = categorias;
        this.carpetaCvs = Path.of(carpetaCvs);
    }

    // ------------------------------------------------------------- dominios

    public List<DominioBloqueado> dominios() {
        return dominios.listar();
    }

    /** Acepta "jobleads.com", "www.JobLeads.com" o "https://www.jobleads.com/es/..." y guarda "jobleads.com". */
    public DominioBloqueado bloquearDominio(String entrada, String motivo) {
        String dominio = normalizarDominio(entrada);
        try {
            return dominios.crear(dominio, motivo);
        } catch (DuplicateKeyException e) {
            throw new Conflicto("El dominio " + dominio + " ya está en la lista (actívalo o desactívalo)");
        }
    }

    public DominioBloqueado actualizarDominio(int id, Boolean activo, String motivo) {
        return dominios.actualizar(id, activo, motivo).orElseThrow(() -> new NoEncontrado("No existe el dominio " + id));
    }

    static String normalizarDominio(String entrada) {
        String t = entrada.strip().toLowerCase(Locale.ROOT);
        if (t.contains("://")) {
            String host = URI.create(t).getHost();
            t = host == null ? t : host;
        }
        t = t.replaceFirst("/.*$", "").replaceFirst(":\\d+$", "").replaceFirst("\\.$", "");
        if (t.startsWith("www.")) {
            t = t.substring(4);
        }
        if (!t.matches("([a-z0-9]([a-z0-9-]*[a-z0-9])?\\.)+[a-z]{2,}")) {
            throw new PeticionInvalida("No parece un dominio válido: " + entrada);
        }
        return t;
    }

    // ----------------------------------------------------------- categorías

    public List<Categoria> categorias() {
        return categorias.listar();
    }

    /**
     * Activar una categoría exige que sus dos CVs estén en la carpeta de CVs:
     * sin CV no se puede preparar ninguna candidatura.
     */
    public Categoria cambiarCategoria(Perfil codigo, boolean activa) {
        if (activa) {
            List<String> faltan = verificador.verificar(carpetaCvs).cvsConProblema().stream()
                    .filter(cv -> cv.perfil() == codigo)
                    .map(CvEstatico::archivo)
                    .toList();
            if (!faltan.isEmpty()) {
                throw new Conflicto("No se puede activar " + codigo + ": faltan o no son válidos " + String.join(", ", faltan)
                        + " en " + carpetaCvs.toAbsolutePath().normalize());
            }
        }
        return categorias.cambiarActiva(codigo, activa).orElseThrow(() -> new NoEncontrado("No existe la categoría " + codigo));
    }
}
