package com.careerradar.analisis;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.careerradar.dominio.Modalidad;
import com.careerradar.dominio.Nivel;
import com.careerradar.dominio.PeriodoSalario;
import com.careerradar.dominio.TipoContrato;
import com.careerradar.dominio.TipoJornada;

/**
 * Lee del anuncio nivel, experiencia, contrato, jornada, horas, salario,
 * modalidad y tecnologías. Criterio conservador: si algo es ambiguo o
 * contradictorio, se deja como no especificado en vez de adivinar.
 */
public class ExtractorCondiciones {

    public Condiciones extraer(OfertaEntrada oferta, PerfilCandidato candidato) {
        String titulo = Texto.palabras(oferta.titulo());
        String descripcion = Texto.palabras(oferta.descripcion());
        String todo = Texto.palabras(oferta.textoCompleto());
        String todoConSignos = Texto.normalizar(oferta.textoCompleto());

        Salario salario = salario(todoConSignos);
        return new Condiciones(
                nivel(titulo, descripcion),
                anosExperiencia(todoConSignos),
                contrato(todo),
                jornada(todo),
                horas(todoConSignos),
                salario == null ? null : salario.min(),
                salario == null ? null : salario.max(),
                salario != null,
                salario == null ? null : salario.periodo(),
                modalidad(Texto.palabras(oferta.ubicacion()), todo, candidato.ciudadNormalizada()),
                tecnologias(todo, candidato));
    }

    /** The ones of the catalogue plus the user's own skills, when the offer names them. */
    private static List<String> tecnologias(String todo, PerfilCandidato candidato) {
        List<String> encontradas = new ArrayList<>(Tecnologias.detectar(todo));
        for (PerfilCandidato.Habilidad h : candidato.habilidades()) {
            String frase = Texto.palabras(h.nombre()).strip();
            if (h.propia() && !frase.isEmpty() && Texto.contiene(todo, frase)) {
                encontradas.add(h.nombre());
            }
        }
        return List.copyOf(encontradas);
    }

    // ---------------------------------------------------------------- nivel

    /**
     * Levels mentioned in a text. {@code inTitle}: words such as "intermediate" only mean the
     * job's level in the title; in a description they usually describe a language level
     * ("intermediate English"), so they are not read there.
     */
    private static Set<Nivel> niveles(String palabras, boolean inTitle) {
        Set<Nivel> n = EnumSet.noneOf(Nivel.class);
        // "semi senior" is a mid level: remove it before looking for "senior".
        String sinSemi = palabras.replace(" semi senior ", " semisenior ");
        if (Texto.contiene(sinSemi, "senior") || Texto.contiene(sinSemi, "tech lead")
                || Texto.contiene(sinSemi, "lead developer")) {
            n.add(Nivel.SENIOR);
        }
        if (Texto.contiene(sinSemi, "mid") || Texto.contiene(sinSemi, "mid level")
                || Texto.contiene(sinSemi, "semisenior") || Texto.contiene(sinSemi, "ssr")
                || (inTitle && (Texto.contiene(sinSemi, "intermediate") || Texto.contiene(sinSemi, "intermedio")
                        || Texto.contiene(sinSemi, "intermedia") || Texto.contiene(sinSemi, "intermedi")))) {
            n.add(Nivel.MID);
        }
        if (Texto.contiene(sinSemi, "junior") || Texto.contiene(sinSemi, "jr")) {
            n.add(Nivel.JUNIOR);
        }
        if (Texto.contiene(sinSemi, "entry level") || Texto.contiene(sinSemi, "sin experiencia")
                || Texto.contiene(sinSemi, "sense experiencia") || Texto.contiene(sinSemi, "no cal experiencia")
                || Texto.contiene(sinSemi, "no es necessaria experiencia") || Texto.contiene(sinSemi, "recent titulat")
                || Texto.contiene(sinSemi, "recent titulada") || Texto.contiene(sinSemi, "acabat de titular")
                || Texto.contiene(sinSemi, "no experience required") || Texto.contiene(sinSemi, "trainee")
                || Texto.contiene(sinSemi, "recien titulado") || Texto.contiene(sinSemi, "recien titulada")
                || Texto.contiene(sinSemi, "graduate")) {
            n.add(Nivel.ENTRY_LEVEL);
        }
        return n;
    }

    /** El título manda; la descripción solo cuenta si menciona un único nivel. */
    static Nivel nivel(String titulo, String descripcion) {
        Set<Nivel> enTitulo = niveles(titulo, true);
        if (enTitulo.size() == 1) {
            return enTitulo.iterator().next();
        }
        if (enTitulo.size() > 1) {
            return Nivel.NO_ESPECIFICADO;
        }
        Set<Nivel> enDescripcion = niveles(descripcion, false);
        return enDescripcion.size() == 1 ? enDescripcion.iterator().next() : Nivel.NO_ESPECIFICADO;
    }

    // ---------------------------------------------------------- experiencia

    private static final Pattern ANOS_ANTES = Pattern.compile(
            "(\\d{1,2})\\s*(?:\\+|-\\s*\\d{1,2}|a\\s+\\d{1,2}|to\\s+\\d{1,2})?\\s*(?:anos?|years?|yrs?|anys?)"
                    + "(?:\\s+(?:de|of|d'|d))?(?:\\s+\\w+)?\\s*(?:experiencia|experience)");
    private static final Pattern ANOS_DESPUES = Pattern.compile(
            "experiencia\\s+(?:minima\\s+|previa\\s+|demostrable\\s+)?(?:de\\s+)?(?:al menos\\s+|minimo\\s+|almenys\\s+|minim\\s+)?(\\d{1,2})\\s*\\+?\\s*(?:anos?|anys?)\\b");

    /** Mínimo de años pedidos, o null si no se menciona. */
    static Integer anosExperiencia(String texto) {
        Integer minimo = null;
        for (Pattern p : List.of(ANOS_ANTES, ANOS_DESPUES)) {
            Matcher m = p.matcher(texto);
            while (m.find()) {
                int n = Integer.parseInt(m.group(1));
                if (n <= 15 && (minimo == null || n < minimo)) {
                    minimo = n;
                }
            }
        }
        return minimo;
    }

    // ------------------------------------------------------------- contrato

    static TipoContrato contrato(String p) {
        Set<TipoContrato> t = EnumSet.noneOf(TipoContrato.class);
        if (Texto.contiene(p, "fijo discontinuo") || Texto.contiene(p, "fix discontinu")) {
            t.add(TipoContrato.FIJO_DISCONTINUO);
        }
        if (Texto.contiene(p, "indefinido") || Texto.contiene(p, "contrato indefinido")
                || Texto.contiene(p, "indefinit") || Texto.contiene(p, "contracte estable")
                || (Texto.contiene(p, "contracte fix") && !Texto.contiene(p, "contracte fix discontinu"))
                || Texto.contiene(p, "permanent contract") || Texto.contiene(p, "contrato estable")
                || (Texto.contiene(p, "contrato fijo") && !Texto.contiene(p, "contrato fijo discontinuo"))) {
            t.add(TipoContrato.INDEFINIDO);
        }
        if (Texto.contiene(p, "contrato temporal") || Texto.contiene(p, "duracion determinada")
                || Texto.contiene(p, "obra y servicio") || Texto.contiene(p, "contrato de sustitucion")
                || Texto.contiene(p, "temporary contract") || Texto.contiene(p, "fixed term")
                || Texto.contiene(p, "contracte temporal") || Texto.contiene(p, "durada determinada")
                || Texto.contiene(p, "contracte de substitucio")) {
            t.add(TipoContrato.TEMPORAL);
        }
        if (Texto.contiene(p, "contrato formativo") || Texto.contiene(p, "contrato en practicas")
                || Texto.contiene(p, "formacion en alternancia") || Texto.contiene(p, "contracte formatiu")
                || Texto.contiene(p, "contracte en practiques") || Texto.contiene(p, "formacio en alternanca")) {
            t.add(TipoContrato.FORMATIVO);
        }
        if (Texto.contiene(p, "practicas curriculares") || Texto.contiene(p, "convenio de practicas")
                || Texto.contiene(p, "internship") || Texto.contiene(p, "practiques curriculars")
                || Texto.contiene(p, "conveni de practiques")) {
            t.add(TipoContrato.PRACTICAS_CURRICULARES);
        }
        if (Texto.contiene(p, "autonomo") || Texto.contiene(p, "freelance") || Texto.contiene(p, "b2b")
                || Texto.contiene(p, "autonom") || Texto.contiene(p, "contracte mercantil")
                || Texto.contiene(p, "contractor")) {
            t.add(TipoContrato.AUTONOMO_B2B);
        }
        return t.size() == 1 ? t.iterator().next() : TipoContrato.NO_ESPECIFICADO;
    }

    // -------------------------------------------------------------- jornada

    static TipoJornada jornada(String p) {
        boolean completa = Texto.contiene(p, "jornada completa") || Texto.contiene(p, "full time")
                || Texto.contiene(p, "tiempo completo") || Texto.contiene(p, "temps complet");
        boolean parcial = Texto.contiene(p, "media jornada") || Texto.contiene(p, "jornada parcial")
                || Texto.contiene(p, "part time") || Texto.contiene(p, "tiempo parcial")
                || Texto.contiene(p, "completa o parcial") || Texto.contiene(p, "parcial o completa")
                || Texto.contiene(p, "mitja jornada") || Texto.contiene(p, "temps parcial");
        boolean turnos = Texto.contiene(p, "turnos rotativos") || Texto.contiene(p, "trabajo a turnos")
                || Texto.contiene(p, "rotating shifts") || Texto.contiene(p, "shift work")
                || Texto.contiene(p, "torns rotatius") || Texto.contiene(p, "treball a torns");
        boolean intensiva = Texto.contiene(p, "jornada intensiva");

        if (completa && parcial) {
            return TipoJornada.NO_ESPECIFICADA;
        }
        if (parcial) {
            return TipoJornada.PARCIAL;
        }
        if (turnos) {
            return TipoJornada.TURNOS;
        }
        // "Jornada completa con intensiva en verano" es una jornada completa.
        if (completa) {
            return TipoJornada.COMPLETA;
        }
        return intensiva ? TipoJornada.INTENSIVA : TipoJornada.NO_ESPECIFICADA;
    }

    // ---------------------------------------------------------------- horas

    private static final Pattern HORAS = Pattern.compile(
            "(\\d{2}(?:[.,]5)?)\\s*(?:h|horas|hours|hrs|hores)\\.?\\s*(?:semanales|a la semana|por semana|/\\s*semana"
                    + "|per week|a week|weekly|/\\s*week|setmanals|a la setmana|per setmana|/\\s*setmana)");
    private static final Pattern HORAS_JORNADA = Pattern.compile("jornada de (\\d{2}(?:[.,]5)?)\\s*(?:h|horas|hores)\\b");

    static BigDecimal horas(String texto) {
        for (Pattern p : List.of(HORAS, HORAS_JORNADA)) {
            Matcher m = p.matcher(texto);
            if (m.find()) {
                BigDecimal h = new BigDecimal(m.group(1).replace(',', '.'));
                if (h.compareTo(BigDecimal.TEN) >= 0 && h.compareTo(BigDecimal.valueOf(60)) <= 0) {
                    return h.setScale(1);
                }
            }
        }
        return null;
    }

    // -------------------------------------------------------------- salario

    /** Salario bruto anual (los mensuales ya multiplicados x 12) y cómo venía. */
    record Salario(BigDecimal min, BigDecimal max, PeriodoSalario periodo) {
    }

    /** Cifra en euros: "22.000", "22,000" o "22000" (5-6 cifras). */
    private static final String EUROS = "€?\\s*(?<![\\d.,])(\\d{1,3}(?:[.,]\\d{3})+|\\d{5,6})(?!\\d)";
    /** Cifra mensual: "1.500", "1,500" o "1500" (3-5 cifras). */
    private static final String EUROS_MES = "€?\\s*(?<![\\d.,])(\\d{1,2}[.,]\\d{3}|\\d{3,5})(?!\\d)";
    private static final String SIMBOLO = "(?:€|eur\\b|euros\\b)";
    private static final String GUION = "\\s*(?:-|–|a|to|hasta)\\s*";
    private static final String MARCA_ANUAL = "(?:€|eur\\b|euros\\b|brutos|bruto|anuales|al ano|/\\s*ano|per year|a year|gross"
            + "|bruts|brut\\b|anuals|a l.any|/\\s*any\\b)";
    private static final String MARCA_MES = "\\s*(?:brutos?\\s*|bruts?\\s*|gross\\s*)?(?:/\\s*mes\\b|al mes\\b|mensuales\\b|mensual\\b|mensuals\\b"
            + "|per month\\b|a month\\b|/\\s*month\\b)";

    /** "22.000 - 26.000 €", "€25,000 to €30,000". */
    private static final Pattern RANGO_EUROS = Pattern.compile(EUROS + "\\s*" + SIMBOLO + "?" + GUION + EUROS + "\\s*" + SIMBOLO + "?");
    /** "22-26k", "22k - 26k €", "€26K – €30K" (como lo escriben Ashby y otros ATS). */
    private static final Pattern RANGO_K = Pattern.compile("\\b(\\d{2,3})\\s*k?\\s*€?" + GUION + "€?\\s*(\\d{2,3})\\s*k\\b");
    /** "24.000 €". */
    private static final Pattern UNICO_EUROS = Pattern.compile(EUROS + "\\s*" + SIMBOLO);
    /** "24k brutos", "30k€". Sin marca de dinero, "10k usuarios" no cuenta. */
    private static final Pattern UNICO_K = Pattern.compile("\\b(\\d{2,3})\\s?k\\s*" + MARCA_ANUAL);
    /** "€28K": el símbolo delante ya marca que es dinero. */
    private static final Pattern UNICO_K_EURO_DELANTE = Pattern.compile("€\\s?(\\d{2,3})\\s?k\\b");
    /** "1.400 - 1.600 € al mes". */
    private static final Pattern RANGO_MES = Pattern.compile(
            EUROS_MES + "\\s*" + SIMBOLO + "?" + GUION + EUROS_MES + "\\s*" + SIMBOLO + MARCA_MES);
    /** "1.500 € brutos/mes", "€2,000 per month". */
    private static final Pattern UNICO_MES = Pattern.compile(EUROS_MES + "\\s*" + SIMBOLO + "?" + MARCA_MES);
    /** Justo después de la cifra (sin llegar a otra cifra): indica que no es un salario anual. */
    private static final Pattern NO_ANUAL = Pattern.compile(
            "^[^0-9]{0,25}?(?:/\\s*mes|al mes|mensual|/\\s*hora|por hora|la hora|/\\s*h\\b|per hour|an hour|per month|a month|/\\s*month)");

    /**
     * Salario bruto anual en EUR, o null si no hay una cifra clara y única.
     * Primero busca cifras anuales; si no hay, mensuales (que se multiplican x 12).
     * Por hora o en netos no se interpreta.
     */
    static Salario salario(String texto) {
        Salario anual = salarioAnual(texto);
        return anual != null ? anual : salarioMensual(texto);
    }

    private static Salario salarioAnual(String texto) {
        for (Pattern rango : List.of(RANGO_EUROS, RANGO_K)) {
            boolean enMiles = rango == RANGO_K;
            Matcher m = rango.matcher(texto);
            while (m.find()) {
                BigDecimal a = euros(m.group(1), enMiles);
                BigDecimal b = euros(m.group(2), enMiles);
                boolean conMoneda = enMiles || m.group().contains("€") || m.group().contains("eur");
                if (conMoneda && esAnual(texto, m.end()) && plausibleAnual(a) && plausibleAnual(b)) {
                    return ordenado(a, b, PeriodoSalario.ANUAL);
                }
            }
        }
        List<BigDecimal> unicos = new ArrayList<>();
        for (Pattern unico : List.of(UNICO_EUROS, UNICO_K, UNICO_K_EURO_DELANTE)) {
            boolean enMiles = unico != UNICO_EUROS;
            Matcher m = unico.matcher(texto);
            while (m.find()) {
                BigDecimal a = euros(m.group(1), enMiles);
                if (esAnual(texto, m.end()) && plausibleAnual(a) && !unicos.contains(a)) {
                    unicos.add(a);
                }
            }
        }
        // Varias cifras sueltas distintas: ambiguo, mejor no guardar nada.
        return unicos.size() == 1 ? new Salario(unicos.get(0), unicos.get(0), PeriodoSalario.ANUAL) : null;
    }

    private static Salario salarioMensual(String texto) {
        Matcher r = RANGO_MES.matcher(texto);
        while (r.find()) {
            BigDecimal a = euros(r.group(1), false);
            BigDecimal b = euros(r.group(2), false);
            if (plausibleMensual(a) && plausibleMensual(b) && !esNeto(texto, r.end())) {
                return ordenado(a.multiply(DOCE), b.multiply(DOCE), PeriodoSalario.MENSUAL);
            }
        }
        List<BigDecimal> unicos = new ArrayList<>();
        Matcher u = UNICO_MES.matcher(texto);
        while (u.find()) {
            BigDecimal a = euros(u.group(1), false);
            boolean conMoneda = u.group().contains("€") || u.group().contains("eur");
            if (conMoneda && plausibleMensual(a) && !esNeto(texto, u.end()) && !unicos.contains(a)) {
                unicos.add(a);
            }
        }
        if (unicos.size() != 1) {
            return null;
        }
        BigDecimal anual = unicos.get(0).multiply(DOCE);
        return new Salario(anual, anual, PeriodoSalario.MENSUAL);
    }

    private static final BigDecimal DOCE = BigDecimal.valueOf(12);

    private static Salario ordenado(BigDecimal a, BigDecimal b, PeriodoSalario periodo) {
        return a.compareTo(b) <= 0 ? new Salario(a, b, periodo) : new Salario(b, a, periodo);
    }

    private static BigDecimal euros(String cifra, boolean enMiles) {
        BigDecimal v = new BigDecimal(cifra.replaceAll("[.,]", ""));
        return (enMiles ? v.multiply(BigDecimal.valueOf(1000)) : v).setScale(2);
    }

    private static boolean plausibleAnual(BigDecimal anual) {
        return anual.compareTo(BigDecimal.valueOf(10_000)) >= 0 && anual.compareTo(BigDecimal.valueOf(300_000)) <= 0;
    }

    private static boolean plausibleMensual(BigDecimal mensual) {
        return mensual.compareTo(BigDecimal.valueOf(600)) >= 0 && mensual.compareTo(BigDecimal.valueOf(15_000)) <= 0;
    }

    private static boolean esAnual(String texto, int fin) {
        return !NO_ANUAL.matcher(texto.substring(fin)).find();
    }

    /** "1.200 € netos al mes": no es bruto, no se puede anualizar sin inventar. */
    private static boolean esNeto(String texto, int fin) {
        int desde = Math.max(0, fin - 40);
        String ventana = texto.substring(desde, Math.min(texto.length(), fin + 10));
        return ventana.contains("neto") || ventana.contains(" net ");
    }

    // ------------------------------------------------------------ modalidad

    /** @param ciudad the user's city, normalised; "" if they have not said it: then no place is "their city" */
    static Modalidad modalidad(String ubicacion, String todo, String ciudad) {
        boolean barcelona = Texto.contiene(ubicacion, "barcelona") || Texto.contiene(todo, "barcelona")
                || Texto.contiene(todo, "bcn");
        boolean esBarcelona = ciudad.equals("barcelona") || ciudad.equals("bcn");
        boolean enSuCiudad = esBarcelona ? barcelona
                : !ciudad.isEmpty() && (Texto.contiene(ubicacion, ciudad) || Texto.contiene(todo, ciudad));
        boolean espana = Texto.contiene(ubicacion, "espana") || Texto.contiene(todo, "espana")
                || Texto.contiene(todo, "spain") || Texto.contiene(todo, "espanya")
                || Texto.contiene(ubicacion, "catalunya") || Texto.contiene(ubicacion, "cataluna")
                || Texto.contiene(todo, "catalunya") || Texto.contiene(todo, "cataluna");
        boolean hibrido = Texto.contieneAfirmativo(todo, "hibrido") || Texto.contieneAfirmativo(todo, "hibrida")
                || Texto.contieneAfirmativo(todo, "hybrid") || Texto.contieneAfirmativo(todo, "teletrabajo parcial")
                || Texto.contiene(todo, "dias de teletrabajo") || Texto.contiene(todo, "dia de teletrabajo")
                || Texto.contiene(todo, "dias en remoto") || Texto.contiene(todo, "days remote")
                || Texto.contiene(todo, "days from home") || Texto.contiene(todo, "dias en oficina")
                || Texto.contiene(todo, "days in the office") || Texto.contiene(todo, "days in office")
                || Texto.contieneAfirmativo(todo, "hibrid") || Texto.contieneAfirmativo(todo, "teletreball parcial")
                || Texto.contiene(todo, "dies de teletreball") || Texto.contiene(todo, "dia de teletreball")
                || Texto.contiene(todo, "dies a l oficina");
        boolean remoto = Texto.contieneAfirmativo(todo, "remoto") || Texto.contieneAfirmativo(todo, "remote")
                || Texto.contieneAfirmativo(todo, "teletrabajo") || Texto.contieneAfirmativo(todo, "en remoto")
                || Texto.contieneAfirmativo(todo, "full remote") || Texto.contieneAfirmativo(todo, "fully remote")
                || Texto.contieneAfirmativo(todo, "teletreball") || Texto.contieneAfirmativo(todo, "en remot");

        if (hibrido) {
            if (!enSuCiudad) {
                return Modalidad.OTRA;
            }
            return esBarcelona ? Modalidad.BARCELONA_HIBRIDO : Modalidad.CIUDAD_HIBRIDO;
        }
        if (remoto) {
            // Remoto desde otro país (o sin país) también vale: no se descarta.
            return (espana || barcelona || enSuCiudad) ? Modalidad.REMOTO_ESPANA : Modalidad.REMOTO_INTERNACIONAL;
        }
        if (enSuCiudad) {
            return esBarcelona ? Modalidad.BARCELONA_PRESENCIAL : Modalidad.CIUDAD_PRESENCIAL;
        }
        return Modalidad.OTRA;
    }
}
