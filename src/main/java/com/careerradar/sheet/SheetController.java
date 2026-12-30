package com.careerradar.sheet;

import java.util.List;

import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.careerradar.auth.UsuarioActual;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Samuel's daily sheet: the dashboard reads the CSV file in the browser and sends its text here.
 * Preview first (saves nothing), then import.
 */
@RestController
@Validated
public class SheetController {

    /** 5 MB of text is about 30 times today's sheet. */
    static final int MAX_CONTENT = 5_000_000;

    private final SheetImportService service;
    private final UsuarioActual usuario;

    public SheetController(SheetImportService service, UsuarioActual usuario) {
        this.service = service;
        this.usuario = usuario;
    }

    public record SheetFile(@NotBlank @Size(max = 255) String fileName, @NotBlank @Size(max = MAX_CONTENT) String content) {
    }

    @PostMapping("/api/sheet/preview")
    public SheetImportService.Report preview(@Valid @RequestBody SheetFile file) {
        return service.preview(usuario.id(), file.fileName(), file.content());
    }

    @PostMapping("/api/sheet/import")
    public SheetImportService.Report importSheet(@Valid @RequestBody SheetFile file) {
        return service.importSheet(usuario.id(), file.fileName(), file.content());
    }

    @GetMapping("/api/sheet/imports")
    public List<SheetImportRepository.ImportSummary> history() {
        return service.history(usuario.id());
    }
}
