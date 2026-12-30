package com.careerradar.cv;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.careerradar.auth.UsuarioActual;
import com.careerradar.servicio.NoEncontrado;

/**
 * Serves the signed-in user's static CVs exactly as they are on disk (never generated or modified).
 * Only the exact file names of {@link CvEstatico} are accepted: no paths, no other files.
 */
@RestController
public class CvController {

    private final CarpetasCvs folders;
    private final UsuarioActual currentUser;
    private final VerificadorCvs checker = new VerificadorCvs();

    public CvController(CarpetasCvs folders, UsuarioActual currentUser) {
        this.folders = folders;
        this.currentUser = currentUser;
    }

    public record CvStatus(String file, String profile, String language, boolean available, String problem) {
    }

    /** Which CVs are ready and which are missing, so the dashboard can warn about them. */
    @GetMapping("/api/cvs")
    public List<CvStatus> status() {
        var result = checker.verificar(folders.de(currentUser.nombreUsuario()));
        return Arrays.stream(CvEstatico.values()).map(cv -> {
            var issue = result.incidencias().stream().filter(i -> i.cv() == cv).findFirst();
            return new CvStatus(cv.archivo(), cv.perfil().name(), cv.idioma().name(), issue.isEmpty(),
                    issue.map(i -> i.problema().name()).orElse(null));
        }).toList();
    }

    /** Opens the PDF in the browser; with ?download=true it is downloaded instead. */
    @GetMapping("/api/cvs/{file}")
    public ResponseEntity<Resource> cv(@PathVariable String file, @RequestParam(defaultValue = "false") boolean download) {
        CvEstatico cv = Arrays.stream(CvEstatico.values())
                .filter(c -> c.archivo().equals(file))
                .findFirst()
                .orElseThrow(() -> new NoEncontrado("No es uno de los CVs estáticos: " + file));
        Path folder = folders.de(currentUser.nombreUsuario());
        boolean usable = checker.verificar(folder).cvsConProblema().stream().noneMatch(c -> c == cv);
        if (!usable) {
            throw new NoEncontrado("El CV " + file + " no está en tu carpeta de CVs (o no es un PDF válido)");
        }
        ContentDisposition disposition = (download ? ContentDisposition.attachment() : ContentDisposition.inline())
                .filename(cv.archivo())
                .build();
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(new FileSystemResource(folder.resolve(cv.archivo())));
    }
}
