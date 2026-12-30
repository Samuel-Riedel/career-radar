package com.careerradar.servicio;

import java.net.URI;
import java.util.List;
import java.util.Locale;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import com.careerradar.dominio.Perfil;
import com.careerradar.persistencia.Categoria;
import com.careerradar.persistencia.CategoriaRepositorio;
import com.careerradar.persistencia.DominioBloqueado;
import com.careerradar.persistencia.DominioBloqueadoRepositorio;

/** Lista negra de dominios (common to every user) y categorías activas (each user their own). */
@Service
public class ConfiguracionServicio {

    private final DominioBloqueadoRepositorio dominios;
    private final CategoriaRepositorio categorias;
    public ConfiguracionServicio(DominioBloqueadoRepositorio dominios, CategoriaRepositorio categorias) {
        this.dominios = dominios;
        this.categorias = categorias;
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

    public List<Categoria> categorias(int usuarioId) {
        return categorias.listar(usuarioId);
    }

    /**
     * A category can be turned on before its CVs exist (2026-12-16, Samuel's decision): its offers are
     * found and scored, the dashboard warns "Faltan CVs de categorías activas" and each offer shows
     * "Falta el PDF". No application can be prepared until the PDF is added.
     */
    public Categoria cambiarCategoria(int usuarioId, Perfil codigo, boolean activa) {
        return categorias.cambiarActiva(usuarioId, codigo, activa).orElseThrow(() -> new NoEncontrado("No existe la categoría " + codigo));
    }
}
