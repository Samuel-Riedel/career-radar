package com.careerradar.sheet;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Reads Samuel's daily job sheet, downloaded from Google Sheets as CSV.
 * <p>
 * The sheet starts with a few summary rows; the real header is the first row that has the
 * link, job title and company columns. Columns are found by name (accents and case ignored),
 * so their order does not matter. Rows with every cell empty are skipped.
 */
public final class SheetParser {

    /** Limits that keep a wrong file from using too much memory. */
    static final int MAX_ROWS = 5_000;
    static final int HEADER_SEARCH_ROWS = 30;

    private SheetParser() {
    }

    /** One job row of the sheet, with the cell values trimmed ("" when the cell is empty). */
    public record SheetRow(int rowNumber, String url, String title, String company, String category, String state,
            String platform, String workMode, String comments, String junior, String date) {
    }

    /** The rows, or why the file could not be read. */
    public record Parsed(List<SheetRow> rows, String error) {

        static Parsed error(String message) {
            return new Parsed(List.of(), message);
        }
    }

    /** Header names accepted for each column (normalized: lower case, no accents, letters and spaces only). */
    private static final Map<String, List<String>> COLUMNS = Map.of(
            "url", List.of("link del puesto", "link", "enlace", "url", "link de la oferta"),
            "title", List.of("puesto de trabajo", "puesto", "titulo", "titulo del puesto"),
            "company", List.of("empresa", "compania"),
            "category", List.of("categoria"),
            "state", List.of("estado"),
            "platform", List.of("plataforma", "portal"),
            "workMode", List.of("modalidad"),
            "comments", List.of("comentarios seguimiento", "comentarios", "descripcion", "notas"),
            "junior", List.of("es junior", "junior"),
            "date", List.of("fecha de aplicacion", "fecha"));

    public static Parsed parse(String content) {
        if (content == null || content.isBlank()) {
            return Parsed.error("El archivo está vacío");
        }
        List<List<String>> table;
        try {
            table = Csv.read(content, MAX_ROWS + HEADER_SEARCH_ROWS);
        } catch (IllegalArgumentException e) {
            return Parsed.error(e.getMessage());
        }
        for (int h = 0; h < Math.min(table.size(), HEADER_SEARCH_ROWS); h++) {
            Map<String, Integer> index = columnIndex(table.get(h));
            if (index.containsKey("url") && index.containsKey("title") && index.containsKey("company")) {
                return new Parsed(rows(table, h, index), null);
            }
        }
        return Parsed.error("No encuentro la fila de cabecera: hacen falta las columnas 'Link del Puesto', "
                + "'Puesto de Trabajo' y 'Empresa'. ¿Es la pestaña de las ofertas, descargada como CSV?");
    }

    private static List<SheetRow> rows(List<List<String>> table, int header, Map<String, Integer> index) {
        List<SheetRow> rows = new ArrayList<>();
        for (int r = header + 1; r < table.size(); r++) {
            List<String> cells = table.get(r);
            if (cells.stream().allMatch(String::isBlank)) {
                continue;
            }
            if (rows.size() == MAX_ROWS) {
                break;
            }
            rows.add(new SheetRow(r + 1, cell(cells, index, "url"), cell(cells, index, "title"),
                    cell(cells, index, "company"), cell(cells, index, "category"), cell(cells, index, "state"),
                    cell(cells, index, "platform"), cell(cells, index, "workMode"), cell(cells, index, "comments"),
                    cell(cells, index, "junior"), cell(cells, index, "date")));
        }
        return rows;
    }

    private static Map<String, Integer> columnIndex(List<String> header) {
        Map<String, Integer> index = new HashMap<>();
        for (int c = 0; c < header.size(); c++) {
            String name = normalize(header.get(c));
            for (var column : COLUMNS.entrySet()) {
                if (!index.containsKey(column.getKey()) && column.getValue().contains(name)) {
                    index.put(column.getKey(), c);
                }
            }
        }
        return index;
    }

    private static String cell(List<String> cells, Map<String, Integer> index, String column) {
        Integer c = index.get(column);
        return c == null || c >= cells.size() ? "" : cells.get(c).strip();
    }

    /** "¿Es Junior?" -> "es junior"; "Comentarios / Seguimiento" -> "comentarios seguimiento". */
    static String normalize(String text) {
        String plain = Normalizer.normalize(text == null ? "" : text, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return plain.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").strip();
    }

    /** Minimal RFC 4180 CSV reader: commas, double quotes, "" inside quotes, line breaks inside quotes. */
    static final class Csv {

        private Csv() {
        }

        static List<List<String>> read(String text, int maxRows) {
            List<List<String>> rows = new ArrayList<>();
            List<String> row = new ArrayList<>();
            StringBuilder cell = new StringBuilder();
            boolean quoted = false;
            int i = text.startsWith("﻿") ? 1 : 0;
            for (; i < text.length(); i++) {
                char ch = text.charAt(i);
                if (quoted) {
                    if (ch == '"' && i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        cell.append('"');
                        i++;
                    } else if (ch == '"') {
                        quoted = false;
                    } else {
                        cell.append(ch);
                    }
                } else if (ch == '"') {
                    quoted = true;
                } else if (ch == ',') {
                    row.add(cell.toString());
                    cell.setLength(0);
                } else if (ch == '\n' || ch == '\r') {
                    if (ch == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') {
                        i++;
                    }
                    row.add(cell.toString());
                    cell.setLength(0);
                    rows.add(row);
                    row = new ArrayList<>();
                    if (rows.size() > maxRows) {
                        throw new IllegalArgumentException("El archivo tiene demasiadas filas (máximo " + MAX_ROWS + ")");
                    }
                } else {
                    cell.append(ch);
                }
            }
            if (quoted) {
                throw new IllegalArgumentException("El CSV está cortado: hay unas comillas sin cerrar");
            }
            if (cell.length() > 0 || !row.isEmpty()) {
                row.add(cell.toString());
                rows.add(row);
            }
            return rows;
        }
    }
}
