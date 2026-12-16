package com.careerradar.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class ApiConfiguracionTest extends PruebaApi {

    @Nested
    class CuentasPortales {

        private static final String INFOJOBS = """
                {"portal": "InfoJobs", "usuarioEmail": "yo@example.com", "metodoAcceso": "PASSWORD",
                 "urlLogin": "https://www.infojobs.net/login", "referenciaGestorClaves": "Bitwarden - InfoJobs"}
                """;

        @Test
        void altaConsultaYEdicion() throws Exception {
            String r = postJson("/api/cuentas-portales", INFOJOBS)
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.portal").value("InfoJobs"))
                    .andExpect(jsonPath("$.referenciaGestorClaves").value("Bitwarden - InfoJobs"))
                    .andReturn().getResponse().getContentAsString();
            int id = Integer.parseInt(r.replaceAll(".*\"id\":(\\d+).*", "$1"));

            getUrl("/api/cuentas-portales").andExpect(jsonPath("$", hasSize(1)));
            putJson("/api/cuentas-portales/" + id, INFOJOBS.replace("PASSWORD", "GOOGLE_OAUTH")
                    .replace("}", ", \"notas\": \"Entro con Google\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.metodoAcceso").value("GOOGLE_OAUTH"))
                    .andExpect(jsonPath("$.notas").value("Entro con Google"));
            getUrl("/api/cuentas-portales/" + id).andExpect(jsonPath("$.metodoAcceso").value("GOOGLE_OAUTH"));
        }

        @Test
        void nuncaAceptaUnaContrasena() throws Exception {
            for (String campo : new String[] {"password", "contrasena", "clave"}) {
                postJson("/api/cuentas-portales", INFOJOBS.replace("{", "{\"" + campo + "\": \"secreto\", "))
                        .andExpect(status().isBadRequest());
            }
            assertThat(contar("cuentas_portales")).isZero();
        }

        @Test
        void laRespuestaNoTieneCamposDeContrasena() throws Exception {
            String r = postJson("/api/cuentas-portales", INFOJOBS).andReturn().getResponse().getContentAsString();
            assertThat(r.toLowerCase()).doesNotContain("password\":", "contrase", "secret", "token");
        }

        @Test
        void validaLosDatos() throws Exception {
            postJson("/api/cuentas-portales", INFOJOBS.replace("yo@example.com", "no-es-un-email"))
                    .andExpect(status().isBadRequest());
            postJson("/api/cuentas-portales", INFOJOBS.replace("PASSWORD", "HUELLA")).andExpect(status().isBadRequest());
            postJson("/api/cuentas-portales", INFOJOBS.replace("https://www.infojobs.net/login", "infojobs.net"))
                    .andExpect(status().isBadRequest());
            postJson("/api/cuentas-portales", INFOJOBS.replace("Bitwarden - InfoJobs", " ")).andExpect(status().isBadRequest());
        }

        @Test
        void unaCuentaPorPortalYSinBorrado() throws Exception {
            postJson("/api/cuentas-portales", INFOJOBS).andExpect(status().isCreated());
            postJson("/api/cuentas-portales", INFOJOBS).andExpect(status().isConflict());
            mvc.perform(delete("/api/cuentas-portales/1")).andExpect(status().isMethodNotAllowed());
            putJson("/api/cuentas-portales/999", INFOJOBS).andExpect(status().isNotFound());
        }
    }

    @Nested
    class DominiosBloqueados {

        @Test
        void listaInicial() throws Exception {
            getUrl("/api/dominios-bloqueados")
                    .andExpect(jsonPath("$", hasSize(2)))
                    .andExpect(jsonPath("$[0].dominio").value("jobleads.com"))
                    .andExpect(jsonPath("$[1].dominio").value("trabajo.org"));
        }

        @Test
        void anadirYDesactivarSinRecompilar() throws Exception {
            String r = postJson("/api/dominios-bloqueados",
                    "{\"dominio\": \"https://www.Ejemplo-Malo.com/ofertas?x=1\", \"motivo\": \"Spam\"}")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.dominio").value("ejemplo-malo.com"))
                    .andExpect(jsonPath("$.activo").value(true))
                    .andReturn().getResponse().getContentAsString();
            int id = Integer.parseInt(r.replaceAll(".*\"id\":(\\d+).*", "$1"));

            postJson("/api/ofertas", ofertaIdeal("https://ofertas.ejemplo-malo.com/1"))
                    .andExpect(jsonPath("$.resultado").value("EXCLUIDA"));

            patchJson("/api/dominios-bloqueados/" + id, "{\"activo\": false}")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.activo").value(false))
                    .andExpect(jsonPath("$.motivo").value("Spam"));

            postJson("/api/ofertas", ofertaIdeal("https://ofertas.ejemplo-malo.com/1"))
                    .andExpect(status().isCreated());
        }

        @Test
        void errores() throws Exception {
            postJson("/api/dominios-bloqueados", "{\"dominio\": \"www.jobleads.com\"}").andExpect(status().isConflict());
            postJson("/api/dominios-bloqueados", "{\"dominio\": \"esto no es un dominio\"}").andExpect(status().isBadRequest());
            patchJson("/api/dominios-bloqueados/999", "{\"activo\": false}").andExpect(status().isNotFound());
            mvc.perform(delete("/api/dominios-bloqueados/1")).andExpect(status().isMethodNotAllowed());
        }
    }

    @Nested
    class Categorias {

        @Test
        void listaInicialConCallCenterDesactivada() throws Exception {
            getUrl("/api/categorias")
                    .andExpect(jsonPath("$", hasSize(5)))
                    .andExpect(jsonPath("$[?(@.codigo == 'CALL_CENTER')].activa").value(false))
                    .andExpect(jsonPath("$[?(@.codigo == 'DEV')].activa").value(true));
        }

        @Test
        void canBeTurnedOnBeforeItsCvsExistAndTheMissingPdfIsReported() throws Exception {
            patchJson("/api/categorias/CALL_CENTER", "{\"activa\": true}")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.activa").value(true));

            postJson("/api/ofertas", oferta("https://x.com/cc", "Acme", "Teleoperador/a", "Atención telefónica", "Barcelona"))
                    .andExpect(status().isCreated());
            assertThat(jdbc.queryForObject("SELECT cv_archivo FROM ofertas", String.class)).isEqualTo("CV_CallCenter_ES.pdf");
            getUrl("/api/cvs").andExpect(jsonPath("$[?(@.file == 'CV_CallCenter_ES.pdf')].available").value(false));
        }

        @Test
        void conSusCvsSeActivaYEmpiezaAProcesar() throws Exception {
            Files.writeString(Path.of(CARPETA_CVS, "CV_CallCenter_ES.pdf"), "%PDF-1.7 prueba");
            Files.writeString(Path.of(CARPETA_CVS, "CV_CallCenter_EN.pdf"), "%PDF-1.7 prueba");

            patchJson("/api/categorias/CALL_CENTER", "{\"activa\": true}")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.activa").value(true));

            postJson("/api/ofertas", oferta("https://x.com/1", "Acme", "Teleoperador/a", "Atención telefónica", "Barcelona"))
                    .andExpect(status().isCreated());
            assertThat(jdbc.queryForObject("SELECT cv_archivo FROM ofertas", String.class)).isEqualTo("CV_CallCenter_ES.pdf");
        }

        @Test
        void desactivarNoPideCvs() throws Exception {
            patchJson("/api/categorias/MOD_OPS", "{\"activa\": false}").andExpect(jsonPath("$.activa").value(false));
            patchJson("/api/categorias/INVENTADA", "{\"activa\": false}").andExpect(status().isBadRequest());
        }
    }
}
