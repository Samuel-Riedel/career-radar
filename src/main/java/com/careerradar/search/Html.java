package com.careerradar.search;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Turns the HTML some APIs return into plain text (only to read it, never to show it as HTML). */
final class Html {

    private static final Pattern BLOCK = Pattern.compile("(?i)<\\s*(br|/p|/li|/h[1-6]|/div|/tr)\\b[^>]*>");
    private static final Pattern TAG = Pattern.compile("<[^>]*>");
    private static final Pattern ENTITY = Pattern.compile("&(#x?[0-9a-fA-F]+|[a-zA-Z]+);");
    private static final Map<String, String> NAMED = Map.ofEntries(
            Map.entry("amp", "&"), Map.entry("lt", "<"), Map.entry("gt", ">"), Map.entry("quot", "\""),
            Map.entry("apos", "'"), Map.entry("nbsp", " "), Map.entry("euro", "€"), Map.entry("ndash", "–"),
            Map.entry("mdash", "—"), Map.entry("hellip", "…"), Map.entry("rsquo", "'"), Map.entry("lsquo", "'"),
            Map.entry("ldquo", "\""), Map.entry("rdquo", "\""), Map.entry("bull", "•"), Map.entry("middot", "·"),
            Map.entry("aacute", "á"), Map.entry("eacute", "é"), Map.entry("iacute", "í"), Map.entry("oacute", "ó"),
            Map.entry("uacute", "ú"), Map.entry("ntilde", "ñ"), Map.entry("Aacute", "Á"), Map.entry("Eacute", "É"),
            Map.entry("Iacute", "Í"), Map.entry("Oacute", "Ó"), Map.entry("Uacute", "Ú"), Map.entry("Ntilde", "Ñ"),
            Map.entry("uuml", "ü"), Map.entry("ccedil", "ç"), Map.entry("iexcl", "¡"), Map.entry("iquest", "¿"),
            Map.entry("ordm", "º"), Map.entry("ordf", "ª"));

    private Html() {
    }

    static String toText(String html) {
        if (html == null || html.isBlank()) {
            return null;
        }
        // Greenhouse sends escaped HTML (&lt;p&gt;...), so decode once before removing tags.
        String s = html.contains("&lt;") ? decode(html) : html;
        s = BLOCK.matcher(s).replaceAll("\n");
        s = TAG.matcher(s).replaceAll(" ");
        s = decode(s);
        s = s.replaceAll("[ \\t\\x0B\\f\\r\\u00A0]+", " ").replaceAll(" *\\n[ \\n]*", "\n").strip();
        return s.isEmpty() ? null : s;
    }

    private static String decode(String s) {
        Matcher m = ENTITY.matcher(s);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String e = m.group(1);
            String r;
            if (e.startsWith("#x") || e.startsWith("#X")) {
                r = codePoint(e.substring(2), 16);
            } else if (e.startsWith("#")) {
                r = codePoint(e.substring(1), 10);
            } else {
                r = NAMED.get(e);
            }
            m.appendReplacement(out, Matcher.quoteReplacement(r == null ? m.group() : r));
        }
        m.appendTail(out);
        return out.toString();
    }

    private static String codePoint(String digits, int radix) {
        try {
            return new String(Character.toChars(Integer.parseInt(digits, radix)));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
