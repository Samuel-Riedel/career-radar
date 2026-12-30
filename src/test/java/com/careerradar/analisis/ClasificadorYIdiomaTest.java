package com.careerradar.analisis;

import static com.careerradar.analisis.Ofertas.oferta;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.careerradar.cv.CvEstatico;
import com.careerradar.dominio.Idioma;
import com.careerradar.dominio.Perfil;

class ClasificadorYIdiomaTest {

    private final ClasificadorPerfil clasificador = new ClasificadorPerfil();
    private final DetectorIdioma idioma = new DetectorIdioma();

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Desarrollador/a Backend Java Junior | Trabajarás con Spring Boot y APIs REST | DEV",
            "Junior Software Engineer | Java microservices | DEV",
            "Técnico/a de Sistemas | Administración de sistemas Linux y redes | IT",
            "QA Tester Junior | Casos de prueba y pruebas manuales | IT",
            "Moderador/a de contenido | Revisión según políticas de contenido | BACK_OFFICE",
            "Fraud Specialist | Fraud investigations | MOD_OPS",
            "Trust & Safety Analyst | Investigations and harmful content | MOD_OPS",
            "Analista OSINT | Investigación en fuentes abiertas | MOD_OPS",
            "Teleoperador/a | Atención al cliente de una compañía eléctrica | CALL_CENTER",
            "Customer Service Agent | Handling inbound calls from customers | CALL_CENTER",
            "Administrativo/a Back Office | Introducción de datos y gestión documental | BACK_OFFICE",
            "Data Entry Clerk | Administrative tasks and data entry in Excel | BACK_OFFICE",
            "Auxiliar administratiu | Tasques administratives i facturació | BACK_OFFICE",
            "Técnico/a de gestión de datos | Calidad de datos y verificación de datos | BACK_OFFICE",
            "Data Annotator | Data labeling for AI models | BACK_OFFICE",
            "Tramitador/a de siniestros | Gestión de expedientes | BACK_OFFICE",
            "KYC Analyst | Banking team in Barcelona | MOD_OPS",
            "AML Analyst | Join our team | MOD_OPS",
            "KYC Quality Specialist | Join our team | MOD_OPS",
            "Analista KYC | Equipo de un banco | MOD_OPS",
            "Content Quality Analyst | Join our team | BACK_OFFICE",
            "Content Operations Specialist | Join our team | BACK_OFFICE",
            "Technical Support Specialist | Join our team | IT",
            "Soporte de aplicaciones | Equipo joven | IT",
            "Prácticas DAM | Empresa en Barcelona | DEV"})
    void asignaElPerfil(String titulo, String descripcion, Perfil esperado) {
        assertThat(clasificador.clasificar(oferta(titulo, descripcion)).perfil()).contains(esperado);
    }

    @Test
    void elTituloPesaMasQueLaDescripcion() {
        // La descripción menciona sistemas y redes, pero el título dice desarrollador.
        var r = clasificador.clasificar(oferta("Desarrollador Java", "Conocimientos de sistemas y redes"));
        assertThat(r.perfil()).contains(Perfil.DEV);
        assertThat(r.enTitulo()).isTrue();
    }

    @Test
    void ofertaMixtaConTelefonoEsCallCenter() {
        // IT encaja, pero pide atención telefónica: soporte mixto => CALL_CENTER.
        var r = clasificador.clasificar(oferta("Técnico de soporte IT", "Resolución de incidencias y atención telefónica a usuarios"));
        assertThat(r.perfil()).contains(Perfil.CALL_CENTER);
    }

    @Test
    void telefonoNegadoNoEsCallCenter() {
        var r = clasificador.clasificar(oferta("Técnico de sistemas", "Administración de sistemas, sin atención telefónica"));
        assertThat(r.perfil()).contains(Perfil.IT);
    }

    @Test
    void sinSenalesNoHayPerfil() {
        assertThat(clasificador.clasificar(oferta("Camarero/a", "Servicio de sala en restaurante")).perfil()).isEmpty();
    }

    @Test
    void noConfundePalabrasParciales() {
        // "javascript" no es "java"; "springfield" no es "spring".
        var r = clasificador.clasificar(oferta("Diseñador gráfico", "javascript en Springfield"));
        assertThat(r.perfil()).isEmpty();
    }

    @Test
    void detectaEspanol() {
        assertThat(idioma.detectar(oferta("Desarrollador Java",
                "Buscamos una persona para nuestro equipo de desarrollo con experiencia en Java y SQL.")))
                .isEqualTo(Idioma.ES);
    }

    @Test
    void detectaIngles() {
        assertThat(idioma.detectar(oferta("Java Developer",
                "We are looking for a developer to join our team. You will work with Java and SQL.")))
                .isEqualTo(Idioma.EN);
    }

    @Test
    void detectsCatalan() {
        assertThat(idioma.detectar(oferta("Tècnic/a informàtic/a",
                "Busquem una persona amb experiència en suport a usuaris. Les seves funcions seran la gestió "
                        + "d'incidències i el manteniment dels equips. Oferim contracte indefinit i jornada completa.")))
                .isEqualTo(Idioma.CA);
        assertThat(idioma.detectar(oferta("Desenvolupador/a Java", "Requisits: Java i SQL. Nivell de català parlat i escrit.")))
                .isEqualTo(Idioma.CA);
    }

    @Test
    void spanishWithSomeCatalanLikeWordsStaysSpanish() {
        // "de", "la", "que", "en", "una" are shared: they must not turn a Spanish offer into Catalan.
        assertThat(idioma.detectar(oferta("Técnico/a de soporte",
                "Buscamos una persona para el equipo de soporte en Barcelona. Ofrecemos contrato indefinido y "
                        + "formación. Requisitos: experiencia con Windows y redes. Se valorará nivel de catalán.")))
                .isEqualTo(Idioma.ES);
    }

    @Test
    void empateOVacioEsEspanol() {
        assertThat(idioma.detectar(oferta("Java", null))).isEqualTo(Idioma.ES);
    }

    @ParameterizedTest
    @CsvSource({
            "DEV, ES, CV_Dev_ES.pdf", "DEV, EN, CV_Dev_EN.pdf",
            "IT, ES, CV_IT_ES.pdf", "IT, EN, CV_IT_EN.pdf",
            "MOD_OPS, ES, CV_ModOps_ES.pdf", "MOD_OPS, EN, CV_ModOps_EN.pdf",
            "CALL_CENTER, ES, CV_CallCenter_ES.pdf", "CALL_CENTER, EN, CV_CallCenter_EN.pdf",
            "BACK_OFFICE, ES, CV_BackOffice_ES.pdf", "BACK_OFFICE, EN, CV_BackOffice_EN.pdf",
            // Catalan offers use the Spanish CV.
            "DEV, CA, CV_Dev_ES.pdf", "IT, CA, CV_IT_ES.pdf", "MOD_OPS, CA, CV_ModOps_ES.pdf",
            "CALL_CENTER, CA, CV_CallCenter_ES.pdf", "BACK_OFFICE, CA, CV_BackOffice_ES.pdf"})
    void cadaPerfilEIdiomaTieneSuCv(Perfil perfil, Idioma idioma, String archivo) {
        assertThat(CvEstatico.para(perfil, idioma).archivo()).isEqualTo(archivo);
    }
}
