package com.careerradar.sheet;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.careerradar.analisis.AnalizadorOfertas.CategoryHint;
import com.careerradar.dominio.CanalEnvio;
import com.careerradar.dominio.EstadoOferta;
import com.careerradar.dominio.Perfil;
import com.careerradar.sheet.SheetParser.SheetRow;

class SheetParserTest {

    /** Same shape as Samuel's sheet: summary rows first, then the header, quoted cells with commas and line breaks. */
    static final String SHEET = """
            ﻿💼 CONTROL DE POSTULACIONES DE EMPLEO,,,,,,,,,,,,,
            "Seguimiento integral de candidaturas, procesos de selección y métricas salariales",,,,,,,,,,,,,
            TOTAL POSTULACIONES,,POR APLICAR,,APLICADAS,,,,,,,,,
            453,,384,,26,,,,,,,,,
            ,,,,,,,,,,,,,
            Fecha de Aplicación,Prioridad,Categoría,Empresa,Puesto de Trabajo,Departamento,¿Es Junior?,Modalidad,Salario Anual (€),Compatibilidad (%),Estado,Comentarios / Seguimiento,Plataforma,Link del Puesto
            2026-12-11,High,IT,Ejemplo Servicios SL,Técnico/a Servicedesk,IT,Sí,Presencial,,80%,Por aplicar,"Publicada 11/12/2026 en Barcelona. Soporte N1, Windows y ""M365"".",Tecnoempleo,https://www.tecnoempleo.com/a
            ,,,,,,,,,,,,,
            2026-12-10,Mid,Out of the Box,Museu,"Documentalista
            audiovisual",Archivo,No,Híbrido,,60%,Aplicado,Nueva 10/12/2026,Domestika,https://www.domestika.org/b
            """;

    @Test
    void findsTheHeaderBelowTheSummaryAndReadsQuotedCells() {
        SheetParser.Parsed parsed = SheetParser.parse(SHEET);

        assertThat(parsed.error()).isNull();
        List<SheetRow> rows = parsed.rows();
        assertThat(rows).hasSize(2);
        SheetRow first = rows.getFirst();
        assertThat(first.rowNumber()).isEqualTo(7);
        assertThat(first.company()).isEqualTo("Ejemplo Servicios SL");
        assertThat(first.title()).isEqualTo("Técnico/a Servicedesk");
        assertThat(first.comments()).isEqualTo("Publicada 11/12/2026 en Barcelona. Soporte N1, Windows y \"M365\".");
        assertThat(first.url()).isEqualTo("https://www.tecnoempleo.com/a");
        assertThat(first.junior()).isEqualTo("Sí");
        assertThat(rows.get(1).title()).isEqualTo("Documentalista\naudiovisual");
        assertThat(rows.get(1).state()).isEqualTo("Aplicado");
    }

    @Test
    void aFileWithoutTheNeededColumnsIsRefusedWithAClearMessage() {
        assertThat(SheetParser.parse("a,b,c\n1,2,3\n").error()).contains("Link del Puesto");
        assertThat(SheetParser.parse("  ").error()).isEqualTo("El archivo está vacío");
        assertThat(SheetParser.parse("Empresa,Puesto,Link\n\"x,y\n").error()).contains("comillas");
    }

    @Test
    void sheetCategoriesBecomeHints() {
        assertThat(SheetImportService.hint(row("Alternativos", ""))).isEqualTo(new CategoryHint(Perfil.EXPLORAR, true));
        assertThat(SheetImportService.hint(row("Out of the Box", ""))).isEqualTo(new CategoryHint(Perfil.EXPLORAR, true));
        assertThat(SheetImportService.hint(row("Dev", ""))).isEqualTo(new CategoryHint(Perfil.DEV, false));
        assertThat(SheetImportService.hint(row("IT", ""))).isEqualTo(new CategoryHint(Perfil.IT, false));
        assertThat(SheetImportService.hint(row("Call Center (Chat/Mod)", "")))
                .isEqualTo(new CategoryHint(Perfil.CALL_CENTER, false));
        assertThat(SheetImportService.hint(row("", ""))).isNull();
    }

    @Test
    void sheetStatesMapToCareerRadarStates() {
        assertThat(SheetImportService.targetState("Aplicado")).isEqualTo(EstadoOferta.APLICADA);
        assertThat(SheetImportService.targetState("No Existe")).isEqualTo(EstadoOferta.CADUCADA);
        assertThat(SheetImportService.targetState("Descartado")).isEqualTo(EstadoOferta.DESCARTADA);
        assertThat(SheetImportService.targetState("En proceso")).isEqualTo(EstadoOferta.ENTREVISTA);
        assertThat(SheetImportService.targetState("Por aplicar")).isNull();
        assertThat(SheetImportService.targetState("")).isNull();
    }

    @Test
    void publicationDateChannelAndLinkChecks() {
        assertThat(SheetImportService.publishedDate("Publicada 11/12/2026 en Barcelona")).isEqualTo(LocalDate.of(2026, 12, 11));
        assertThat(SheetImportService.publishedDate("Nueva 3/1/2027")).isEqualTo(LocalDate.of(2027, 1, 3));
        // "Actualizada" is not the publication date; impossible dates are ignored.
        assertThat(SheetImportService.publishedDate("Actualizada 11/12/2026")).isNull();
        assertThat(SheetImportService.publishedDate("Publicada 31/02/2026")).isNull();

        assertThat(SheetImportService.channel("https://jobs.ashbyhq.com/qonto/1")).isEqualTo(CanalEnvio.ATS_EXTERNO);
        assertThat(SheetImportService.channel("https://www.tecnoempleo.com/x")).isEqualTo(CanalEnvio.PORTAL_INTERNO);

        assertThat(SheetImportService.invalidReason(withUrl("ftp://x.com/a"))).isEqualTo("El enlace no es una dirección web");
        assertThat(SheetImportService.invalidReason(withUrl("Ver oferta"))).isEqualTo("El enlace no es una dirección web");
        assertThat(SheetImportService.invalidReason(withUrl(""))).isEqualTo("Falta el enlace");
        assertThat(SheetImportService.invalidReason(withUrl("https://x.com/a"))).isNull();
    }

    @Test
    void theRowBecomesAnOfferWithOnlyWhatTheSheetSays() {
        var entry = SheetImportService.entry(new SheetRow(10, "https://www.tecnoempleo.com/a", "Técnico IT", "Acme", "IT",
                "", "", "Híbrido", "En Barcelona (21.000€ - 24.000€ b/a)", "Sí", "2026-12-11"));
        assertThat(entry.descripcion()).isEqualTo("En Barcelona (21.000€ - 24.000€ b/a)\nModalidad: Híbrido\nPuesto junior.");
        // No platform in the sheet: the link's host is used.
        assertThat(entry.portalOrigen()).isEqualTo("www.tecnoempleo.com");
    }

    private static SheetRow row(String category, String state) {
        return new SheetRow(10, "https://x.com/a", "Puesto", "Acme", category, state, "Portal", "", "", "", "");
    }

    private static SheetRow withUrl(String url) {
        return new SheetRow(10, url, "Puesto", "Acme", "", "", "Portal", "", "", "", "");
    }
}
