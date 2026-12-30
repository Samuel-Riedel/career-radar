package com.careerradar.servicio;

import java.util.List;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import com.careerradar.persistencia.CuentaPortal;
import com.careerradar.persistencia.CuentaPortalRepositorio;

/** Directorio de cuentas de portales. Solo referencias al gestor de contraseñas, nunca contraseñas. */
@Service
public class CuentaPortalServicio {

    private final CuentaPortalRepositorio cuentas;

    public CuentaPortalServicio(CuentaPortalRepositorio cuentas) {
        this.cuentas = cuentas;
    }

    public record Datos(String portal, String usuarioEmail, String metodoAcceso, String urlLogin,
            String referenciaGestorClaves, String notas) {
    }

    public List<CuentaPortal> listar(int usuarioId) {
        return cuentas.listar(usuarioId);
    }

    public CuentaPortal buscar(int usuarioId, int id) {
        return cuentas.buscar(usuarioId, id).orElseThrow(() -> new NoEncontrado("No existe la cuenta " + id));
    }

    public CuentaPortal crear(int usuarioId, Datos d) {
        try {
            return cuentas.crear(usuarioId, d.portal().strip(), d.usuarioEmail().strip(), d.metodoAcceso(), d.urlLogin().strip(),
                    d.referenciaGestorClaves().strip(), d.notas());
        } catch (DuplicateKeyException e) {
            throw new Conflicto("Ya hay una cuenta para el portal " + d.portal());
        }
    }

    public CuentaPortal actualizar(int usuarioId, int id, Datos d) {
        try {
            return cuentas.actualizar(usuarioId, id, d.portal().strip(), d.usuarioEmail().strip(), d.metodoAcceso(),
                    d.urlLogin().strip(), d.referenciaGestorClaves().strip(), d.notas())
                    .orElseThrow(() -> new NoEncontrado("No existe la cuenta " + id));
        } catch (DuplicateKeyException e) {
            throw new Conflicto("Ya hay otra cuenta para el portal " + d.portal());
        }
    }
}
