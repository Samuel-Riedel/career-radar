package com.careerradar.cv;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Comprueba que todos los PDFs estáticos ({@link CvEstatico}) están en la carpeta de CVs.
 * Solo lee: nunca crea, copia ni modifica archivos.
 */
public class VerificadorCvs {

    private static final byte[] CABECERA_PDF = "%PDF-".getBytes(StandardCharsets.US_ASCII);

    public enum Problema {
        CARPETA_NO_EXISTE,
        FALTA,
        NO_LEGIBLE,
        VACIO,
        NO_ES_PDF
    }

    /** Un CV con problema (o la carpeta, si {@code cv} es null). */
    public record Incidencia(CvEstatico cv, Path ruta, Problema problema) {

        public String mensaje() {
            return switch (problema) {
                case CARPETA_NO_EXISTE -> "La carpeta de CVs no existe: " + ruta;
                case FALTA -> "Falta " + cv.archivo() + " (" + ruta + ")";
                case NO_LEGIBLE -> cv.archivo() + " existe pero no se puede leer (permisos)";
                case VACIO -> cv.archivo() + " está vacío (0 bytes)";
                case NO_ES_PDF -> cv.archivo() + " no parece un PDF (no empieza por %PDF-)";
            };
        }
    }

    public record Resultado(Path carpeta, List<Incidencia> incidencias) {

        public boolean todoCorrecto() {
            return incidencias.isEmpty();
        }

        public List<CvEstatico> cvsConProblema() {
            return incidencias.stream().filter(i -> i.cv() != null).map(Incidencia::cv).toList();
        }
    }

    public Resultado verificar(Path carpeta) {
        Path absoluta = carpeta.toAbsolutePath().normalize();
        if (!Files.isDirectory(absoluta)) {
            List<Incidencia> todas = new ArrayList<>();
            todas.add(new Incidencia(null, absoluta, Problema.CARPETA_NO_EXISTE));
            Arrays.stream(CvEstatico.values())
                    .map(cv -> new Incidencia(cv, absoluta.resolve(cv.archivo()), Problema.FALTA))
                    .forEach(todas::add);
            return new Resultado(absoluta, List.copyOf(todas));
        }

        List<Incidencia> incidencias = new ArrayList<>();
        for (CvEstatico cv : CvEstatico.values()) {
            Path ruta = absoluta.resolve(cv.archivo());
            Problema problema = comprobarArchivo(ruta);
            if (problema != null) {
                incidencias.add(new Incidencia(cv, ruta, problema));
            }
        }
        return new Resultado(absoluta, List.copyOf(incidencias));
    }

    private Problema comprobarArchivo(Path ruta) {
        if (!Files.isRegularFile(ruta)) {
            return Problema.FALTA;
        }
        if (!Files.isReadable(ruta)) {
            return Problema.NO_LEGIBLE;
        }
        try (InputStream in = Files.newInputStream(ruta)) {
            byte[] inicio = in.readNBytes(CABECERA_PDF.length);
            if (inicio.length == 0) {
                return Problema.VACIO;
            }
            return Arrays.equals(inicio, CABECERA_PDF) ? null : Problema.NO_ES_PDF;
        } catch (IOException e) {
            return Problema.NO_LEGIBLE;
        }
    }
}
