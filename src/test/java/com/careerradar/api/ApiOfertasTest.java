package com.careerradar.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class ApiOfertasTest extends PruebaApi {

    private long crear(String json) throws Exception {
        String r = postJson("/api/ofertas", json).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return Long.parseLong(r.replaceAll(".*\"id\":(\\d+).*", "$1"));
    }

    /** La fila completa como texto, para comprobar que no cambia ni un campo. */
    private String fila(long id) {
        return jdbc.queryForObject("SELECT row_to_json(o)::text FROM ofertas o WHERE id = ?", String.class, id);
    }

    @Nested
    class Registro {

        @Test
        void creaLaOfertaConSuHistorialInicial() throws Exception {
            postJson("/api/ofertas", ofertaIdeal("https://www.infojobs.net/oferta/1"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.resultado").value("CREADA"))
                    .andExpect(jsonPath("$.estado").value("LISTA_PARA_REVISAR"))
                    .andExpect(jsonPath("$.score").value(100))
                    .andExpect(jsonPath("$.esVentaEnFrio").value(false));

            long id = jdbc.queryForObject("SELECT id FROM ofertas", Long.class);
            getUrl("/api/ofertas/" + id)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.resumen.cvArchivo").value("CV_Dev_ES.pdf"))
                    .andExpect(jsonPath("$.resumen.tecnologias", hasSize(6)))
                    .andExpect(jsonPath("$.resumen.salarioPeriodoOrigen").value("ANUAL"))
                    .andExpect(jsonPath("$.desgloseScore.total").value(100))
                    .andExpect(jsonPath("$.desgloseScore.componentes", hasSize(5)))
                    .andExpect(jsonPath("$.historial", hasSize(1)))
                    .andExpect(jsonPath("$.historial[0].estadoAnterior").value(nullValue()))
                    .andExpect(jsonPath("$.historial[0].estadoNuevo").value("LISTA_PARA_REVISAR"));
        }

        @Test
        void guardaLaUrlNormalizada() throws Exception {
            crear(ofertaIdeal("https://WWW.InfoJobs.net/oferta/1/?utm_source=x#top"));
            assertThat(jdbc.queryForObject("SELECT url_oferta FROM ofertas", String.class))
                    .isEqualTo("https://www.infojobs.net/oferta/1");
        }

        @Test
        void esIdempotenteYNoModificaLaExistente() throws Exception {
            long id = crear(ofertaIdeal("https://www.infojobs.net/oferta/1"));
            String antes = fila(id);

            // Misma URL; misma URL con seguimiento; otra URL con misma empresa + título + portal.
            for (String json : new String[] {
                    ofertaIdeal("https://www.infojobs.net/oferta/1"),
                    ofertaIdeal("https://www.infojobs.net/oferta/1?utm_campaign=z"),
                    oferta("https://www.infojobs.net/oferta/999", " ACME ", "desarrollador/a backend java  junior",
                            "Otra descripción distinta", "Madrid")}) {
                postJson("/api/ofertas", json)
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.resultado").value("DUPLICADA"))
                        .andExpect(jsonPath("$.id").value(id));
            }
            assertThat(contar("ofertas")).isEqualTo(1);
            assertThat(contar("historial_estados")).isEqualTo(1);
            assertThat(fila(id)).isEqualTo(antes);
        }

        @Test
        void dominioBloqueadoNoSeGuarda() throws Exception {
            postJson("/api/ofertas", ofertaIdeal("https://es.trabajo.org/oferta/1"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.resultado").value("EXCLUIDA"))
                    .andExpect(jsonPath("$.id").value(nullValue()))
                    .andExpect(jsonPath("$.motivos", contains("DOMINIO_BLOQUEADO: trabajo.org")));
            assertThat(contar("ofertas")).isZero();
        }

        @Test
        void callCenterDesactivadoNoSeGuarda() throws Exception {
            postJson("/api/ofertas", oferta("https://x.com/1", "Acme", "Teleoperador/a", "Atención telefónica", "Barcelona"))
                    .andExpect(jsonPath("$.resultado").value("EXCLUIDA"))
                    .andExpect(jsonPath("$.motivos", contains("CATEGORIA_INACTIVA: CALL_CENTER")));
        }

        @Test
        void ventaEnFrioSeGuardaMarcada() throws Exception {
            postJson("/api/ofertas", oferta("https://x.com/1", "Acme", "Desarrollador Java Junior",
                    "Java y SQL en Barcelona. Incluye algo de cold calling.", "Barcelona"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.esVentaEnFrio").value(true));
            assertThat(jdbc.queryForObject("SELECT es_venta_en_frio FROM ofertas", Boolean.class)).isTrue();
        }

        @Test
        void validaLaEntrada() throws Exception {
            // Falta canalEnvio.
            postJson("/api/ofertas", """
                    {"url": "https://x.com/1", "portalOrigen": "InfoJobs", "empresa": "A", "titulo": "Desarrollador Java"}
                    """).andExpect(status().isBadRequest());
            // URL que no es http(s).
            postJson("/api/ofertas", ofertaIdeal("ftp://x.com/1")).andExpect(status().isBadRequest());
            // Campo desconocido.
            postJson("/api/ofertas", ofertaIdeal("https://x.com/1").replace("{", "{\"inventado\": 1, "))
                    .andExpect(status().isBadRequest());
            // Cuenta de portal que no existe.
            postJson("/api/ofertas", ofertaIdeal("https://x.com/1").replace("{", "{\"cuentaPortalId\": 99, "))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail", containsString("No existe la cuenta de portal 99")));
            assertThat(contar("ofertas")).isZero();
        }

        @Test
        void enlazaConUnaCuentaDePortal() throws Exception {
            jdbc.update("""
                    INSERT INTO cuentas_portales (usuario_id, portal, usuario_email, metodo_acceso, url_login, referencia_gestor_claves)
                    VALUES (fn_propietario_inicial(), 'InfoJobs', 'yo@example.com', 'PASSWORD', 'https://www.infojobs.net/login', 'Bitwarden - InfoJobs')
                    """);
            int cuenta = jdbc.queryForObject("SELECT id FROM cuentas_portales", Integer.class);
            long id = crear(ofertaIdeal("https://x.com/1").replace("{", "{\"cuentaPortalId\": " + cuenta + ", "));
            getUrl("/api/ofertas/" + id).andExpect(jsonPath("$.cuentaPortalId").value(cuenta));
        }
    }

    @Nested
    class Cola {

        @Test
        void ordenadaPorPuntuacionYConFiltros() throws Exception {
            crear(oferta("https://x.com/medio", "B", "Desarrollador Java", "Java en Barcelona", "Barcelona"));
            crear(ofertaIdeal("https://x.com/ideal"));
            crear(oferta("https://x.com/frio", "C", "Desarrollador Java Junior",
                    "Java, SQL y Docker en Barcelona. Algo de televenta.", "Barcelona"));
            crear(oferta("https://x.com/it", "D", "Técnico de Sistemas Junior", "Linux y redes en Barcelona", "Barcelona"));

            getUrl("/api/ofertas/cola")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(4)))
                    .andExpect(jsonPath("$[0].urlOferta").value("https://x.com/ideal"));
            String cola = getUrl("/api/ofertas/cola").andReturn().getResponse().getContentAsString();
            assertThat(puntuaciones(cola)).isSortedAccordingTo((a, b) -> b - a);

            getUrl("/api/ofertas/cola?ventasEnFrio=SOLO").andExpect(jsonPath("$[*].urlOferta", contains("https://x.com/frio")));
            getUrl("/api/ofertas/cola?ventasEnFrio=EXCLUIR").andExpect(jsonPath("$", hasSize(3)));
            getUrl("/api/ofertas/cola?perfil=IT").andExpect(jsonPath("$[*].urlOferta", contains("https://x.com/it")));
            getUrl("/api/ofertas/cola?scoreMinimo=95").andExpect(jsonPath("$[*].urlOferta", contains("https://x.com/ideal")));
            // "medio" no dice nivel: 83 puntos. Las otras tres son junior en Barcelona: 90 o más.
            getUrl("/api/ofertas/cola?estado=DETECTADA").andExpect(jsonPath("$[*].urlOferta", contains("https://x.com/medio")));
            getUrl("/api/ofertas/cola?estado=LISTA_PARA_REVISAR").andExpect(jsonPath("$", hasSize(3)));
            getUrl("/api/ofertas/cola?limite=2").andExpect(jsonPath("$", hasSize(2)));
        }

        @Test
        void soloMuestraCategoriasActivas() throws Exception {
            crear(ofertaIdeal("https://x.com/dev"));
            crear(oferta("https://x.com/it", "D", "Técnico de Sistemas Junior", "Linux y redes en Barcelona", "Barcelona"));
            patchJson("/api/categorias/IT", "{\"activa\": false}").andExpect(status().isOk());
            getUrl("/api/ofertas/cola").andExpect(jsonPath("$[*].urlOferta", contains("https://x.com/dev")));
        }

        @Test
        void parametrosFueraDeRango() throws Exception {
            getUrl("/api/ofertas/cola?limite=0").andExpect(status().isBadRequest());
            getUrl("/api/ofertas/cola?scoreMinimo=101").andExpect(status().isBadRequest());
            getUrl("/api/ofertas/cola?ventasEnFrio=QUIZAS").andExpect(status().isBadRequest());
        }

        private java.util.List<Integer> puntuaciones(String json) {
            return java.util.regex.Pattern.compile("\"scoreCompatibilidad\":(\\d+)").matcher(json).results()
                    .map(m -> Integer.parseInt(m.group(1))).toList();
        }
    }

    @Nested
    class LevelFilter {

        @Test
        void hidesMidAndSeniorOrShowsOnlyJunior() throws Exception {
            crear(ofertaIdeal("https://x.com/junior"));
            crear(oferta("https://x.com/senior", "B", "Senior Java Developer",
                    "Java en Barcelona. Más de 5 años de experiencia.", "Barcelona"));
            crear(oferta("https://x.com/sin-nivel", "C", "Desarrollador Java", "Java en Barcelona", "Barcelona"));
            assertThat(jdbc.queryForList("SELECT nivel FROM ofertas ORDER BY url_oferta", String.class))
                    .containsExactly("JUNIOR", "SENIOR", "NO_ESPECIFICADO");

            getUrl("/api/ofertas/cola").andExpect(jsonPath("$", hasSize(3)));
            getUrl("/api/ofertas/cola?nivel=JUNIOR,ENTRY_LEVEL,NO_ESPECIFICADO")
                    .andExpect(jsonPath("$", hasSize(2)))
                    .andExpect(jsonPath("$[?(@.nivel == 'SENIOR')]", hasSize(0)));
            getUrl("/api/ofertas/cola?nivel=JUNIOR,ENTRY_LEVEL")
                    .andExpect(jsonPath("$", hasSize(1)))
                    .andExpect(jsonPath("$[0].nivel").value("JUNIOR"));
            getUrl("/api/ofertas/cola?nivel=EXPERTO").andExpect(status().isBadRequest());
            // Only a view filter: nothing is deleted.
            assertThat(contar("ofertas")).isEqualTo(3);
        }
    }

    @Nested
    class SortAndSearch {

        private long first, second, third;

        @BeforeEach
        void threeOffers() throws Exception {
            first = crear(ofertaIdeal("https://x.com/a"));                                     // highest score, added first
            second = crear(oferta("https://x.com/b", "Compañía Ñandú", "Desarrollador Java",
                    "Java en Barcelona", "Barcelona"));
            third = crear(oferta("https://x.com/c", "Remota SL", "Senior Java Developer 100% remoto",
                    "Java. Remoto desde cualquier país. Más de 5 años de experiencia.", "Remote"));
            jdbc.update("UPDATE ofertas SET fecha_publicacion = DATE '2026-12-01' WHERE id = ?", second);
            jdbc.update("UPDATE ofertas SET fecha_publicacion = DATE '2026-11-01' WHERE id = ?", third);
        }

        private java.util.List<Long> ids(String query) throws Exception {
            // get(URI) sends the query exactly as written (get(String) would encode the % signs a second time).
            String body = comoAdmin(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(
                    java.net.URI.create("/api/ofertas/cola" + query))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            return com.jayway.jsonpath.JsonPath.<java.util.List<Number>>read(body, "$[*].id").stream().map(Number::longValue).toList();
        }

        @Test
        void sortsByScoreBothWays() throws Exception {
            java.util.List<Long> best = ids("");
            assertThat(best.getFirst()).isEqualTo(first);
            assertThat(ids("?orden=SCORE_DESC")).isEqualTo(best);
            assertThat(ids("?orden=SCORE_ASC")).isEqualTo(best.reversed());
            java.util.List<Integer> scores = jdbc.queryForList("SELECT score_compatibilidad FROM ofertas WHERE id IN (?, ?, ?)"
                    + " ORDER BY score_compatibilidad DESC", Integer.class, best.get(0), best.get(1), best.get(2));
            assertThat(scores).isSortedAccordingTo(java.util.Comparator.reverseOrder());
        }

        @Test
        void sortsByWhenTheyWereAddedOrPublished() throws Exception {
            assertThat(ids("?orden=ADDED_NEWEST")).containsExactly(third, second, first);
            assertThat(ids("?orden=ADDED_OLDEST")).containsExactly(first, second, third);
            // Offers without a publication date go last.
            assertThat(ids("?orden=PUBLISHED_NEWEST").subList(0, 2)).containsExactly(second, third);
            getUrl("/api/ofertas/cola?orden=AL_AZAR").andExpect(status().isBadRequest());
        }

        @Test
        void searchesTitleCompanyAndPortalIgnoringCaseAndAccents() throws Exception {
            assertThat(ids("?texto=nandu")).containsExactly(second);
            // As a parameter: the mock request would read non-ASCII characters in a raw query as ISO-8859-1.
            comoAdmin(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/ofertas/cola")
                            .param("texto", "COMPAÑÍA java"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(1)))
                    .andExpect(jsonPath("$[0].id").value(second));
            assertThat(ids("?texto=senior%20remoto")).containsExactly(third);
            assertThat(ids("?texto=java")).hasSize(3);
            // LIKE wildcards are plain characters, not "match anything".
            assertThat(ids("?texto=%25")).containsExactly(third);   // only the "100%" title, not every offer
            assertThat(ids("?texto=_")).isEmpty();
        }

        @Test
        void filtersByKindOfJobAcrossCategories() throws Exception {
            long trust = crear(oferta("https://x.com/t", "T", "Trust & Safety Analyst", "Investigations", "Barcelona"));
            long content = crear(oferta("https://x.com/q", "Q", "Content Quality Analyst", "Content policies", "Barcelona"));
            long fraud = crear(oferta("https://x.com/f", "F", "Analista de Fraude/Pagos", "Fraude", "Barcelona"));
            long kyc = crear(oferta("https://x.com/k", "K", "KYC Analyst", "Data entry", "Barcelona"));
            long intern = crear(oferta("https://x.com/p", "P", "Prácticas DAM", "Programación", "Barcelona"));
            // The category does not matter, only the title.
            jdbc.update("UPDATE ofertas SET perfil_asignado = 'BACK_OFFICE',"
                    + " cv_archivo = replace(cv_archivo, 'ModOps', 'BackOffice') WHERE id = ?", kyc);

            assertThat(ids("?puesto=TRUST_SAFETY")).containsExactly(trust);
            long osint = crear(oferta("https://x.com/o", "O", "OSINT Investigator", "OSINT", "Barcelona"));
            long both = crear(oferta("https://x.com/b2", "B2", "Trust & Safety / OSINT Analyst", "OSINT", "Barcelona"));
            assertThat(ids("?puesto=OSINT")).containsExactlyInAnyOrder(osint, both);
            assertThat(ids("?puesto=TRUST_SAFETY")).containsExactlyInAnyOrder(trust, both);
            jdbc.update("UPDATE ofertas SET titulo_puesto = 'Otro puesto' WHERE id IN (?, ?)", osint, both);
            assertThat(ids("?puesto=CONTENT")).containsExactly(content);
            jdbc.update("UPDATE ofertas SET titulo_puesto = 'Business Intelligence Analyst' WHERE id = ?", third);
            assertThat(ids("?puesto=TRUST_SAFETY")).containsExactly(trust);
            assertThat(ids("?puesto=FRAUD")).containsExactly(fraud);
            assertThat(ids("?puesto=KYC")).containsExactly(kyc);
            assertThat(ids("?puesto=TRUST_SAFETY,CONTENT,FRAUD,KYC")).containsExactlyInAnyOrder(trust, content, fraud, kyc);
            assertThat(ids("?puesto=JUNIOR_DEV")).contains(intern).doesNotContain(kyc);
            assertThat(ids("?puesto=FRAUD&texto=pagos")).containsExactly(fraud);
            assertThat(ids("")).hasSize(10);
            getUrl("/api/ofertas/cola?puesto=ASTRONAUTA").andExpect(status().isBadRequest());
        }

        @Test
        void filtersByWorkMode() throws Exception {
            String mode = jdbc.queryForObject("SELECT modalidad FROM ofertas WHERE id = ?", String.class, third);
            assertThat(mode).isEqualTo("REMOTO_INTERNACIONAL");
            assertThat(ids("?modalidad=REMOTO_INTERNACIONAL")).containsExactly(third);
            assertThat(ids("?modalidad=BARCELONA_PRESENCIAL,BARCELONA_HIBRIDO,REMOTO_ESPANA")).doesNotContain(third).hasSize(2);
            getUrl("/api/ofertas/cola?modalidad=LUNA").andExpect(status().isBadRequest());
        }
    }

    @Nested
    class AlreadyApplied {

        private org.springframework.test.web.servlet.ResultActions queued(long id) throws Exception {
            return getUrl("/api/ofertas/" + id).andExpect(status().isOk());
        }

        @Test
        void warnsAboutTheSameJobOnAnotherPortalAndOtherJobsInTheCompany() throws Exception {
            long applied = crear(oferta("https://x.com/1", "Satispay", "KYC Analyst (Fincrime Operations)", "Fraud", "Barcelona"));
            long same = crear(oferta("https://y.com/1", "Satispay S.L.", "KYC Analyst", "Fraud", "Barcelona"));
            long other = crear(oferta("https://y.com/2", "Satispay", "Java Developer", "Java", "Barcelona"));
            long unrelated = crear(oferta("https://y.com/3", "Acme", "KYC Analyst", "Fraud", "Barcelona"));
            queued(same).andExpect(jsonPath("$.resumen.candidaturasPrevias", hasSize(0)));     // nothing applied yet

            patchJson("/api/ofertas/" + applied + "/estado", "{\"estado\": \"APLICADA\"}").andExpect(status().isOk());

            queued(same).andExpect(jsonPath("$.resumen.candidaturasPrevias", hasSize(1)))
                    .andExpect(jsonPath("$.resumen.candidaturasPrevias[0].id").value(applied))
                    .andExpect(jsonPath("$.resumen.candidaturasPrevias[0].coincidencia").value("SAME_JOB"))
                    .andExpect(jsonPath("$.resumen.candidaturasPrevias[0].fechaAplicacion").value(notNullValue()));
            queued(other).andExpect(jsonPath("$.resumen.candidaturasPrevias[0].coincidencia").value("SAME_COMPANY"));
            queued(unrelated).andExpect(jsonPath("$.resumen.candidaturasPrevias", hasSize(0)));
            queued(applied).andExpect(jsonPath("$.resumen.candidaturasPrevias", hasSize(0)));  // never itself
            getUrl("/api/ofertas/cola").andExpect(jsonPath("$[?(@.id == " + same + ")].candidaturasPrevias[0].id").value((int) applied));

            // Still an application after the ad expires, but not if it went back to pending (marked by mistake).
            patchJson("/api/ofertas/" + applied + "/estado", "{\"estado\": \"CADUCADA\"}").andExpect(status().isOk());
            queued(same).andExpect(jsonPath("$.resumen.candidaturasPrevias", hasSize(1)));
            patchJson("/api/ofertas/" + applied + "/estado", "{\"estado\": \"DETECTADA\"}").andExpect(status().isOk());
            queued(same).andExpect(jsonPath("$.resumen.candidaturasPrevias", hasSize(0)));
        }

        @Test
        void expiredOrDiscardedWithoutApplyingDoesNotCount() throws Exception {
            long gone = crear(oferta("https://x.com/1", "Acme", "KYC Analyst", "Fraud", "Barcelona"));
            long same = crear(oferta("https://y.com/1", "Acme SL", "KYC Analyst", "Fraud", "Barcelona"));
            patchJson("/api/ofertas/" + gone + "/estado", "{\"estado\": \"CADUCADA\"}").andExpect(status().isOk());
            queued(same).andExpect(jsonPath("$.resumen.candidaturasPrevias", hasSize(0)));
        }
    }

    @Nested
    class CambioDeEstado {

        @Test
        void registraCadaCambioEnElHistorial() throws Exception {
            long id = crear(ofertaIdeal("https://x.com/1"));

            patchJson("/api/ofertas/" + id + "/estado", "{\"estado\": \"APLICADA\", \"comentario\": \"Enviada a mano\"}")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.resumen.estado").value("APLICADA"))
                    .andExpect(jsonPath("$.fechaAplicacion").value(notNullValue()))
                    .andExpect(jsonPath("$.historial", hasSize(2)))
                    .andExpect(jsonPath("$.historial[1].estadoAnterior").value("LISTA_PARA_REVISAR"))
                    .andExpect(jsonPath("$.historial[1].estadoNuevo").value("APLICADA"))
                    .andExpect(jsonPath("$.historial[1].comentario").value("Enviada a mano"));

            patchJson("/api/ofertas/" + id + "/estado", "{\"estado\": \"ENTREVISTA\"}").andExpect(status().isOk());
            patchJson("/api/ofertas/" + id + "/estado", "{\"estado\": \"DESCARTADA\", \"motivoDescarte\": \"No me convence\"}")
                    .andExpect(jsonPath("$.motivoDescarte").value("No me convence"))
                    .andExpect(jsonPath("$.historial", hasSize(4)));

            // Ya no aparece en la cola por defecto, pero sigue guardada.
            getUrl("/api/ofertas/cola").andExpect(jsonPath("$", hasSize(0)));
            assertThat(contar("ofertas")).isEqualTo(1);
        }

        @Test
        void theCompanyTurningSamuelDownIsRechazadaWithItsReason() throws Exception {
            long id = crear(ofertaIdeal("https://x.com/rechazo"));
            patchJson("/api/ofertas/" + id + "/estado", "{\"estado\": \"APLICADA\"}").andExpect(status().isOk());
            patchJson("/api/ofertas/" + id + "/estado", "{\"estado\": \"ENTREVISTA\"}").andExpect(status().isOk());
            patchJson("/api/ofertas/" + id + "/estado", "{\"estado\": \"RECHAZADA\", \"motivoDescarte\": \"Tras la entrevista\"}")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.resumen.estado").value("RECHAZADA"))
                    .andExpect(jsonPath("$.motivoDescarte").value("Tras la entrevista"))
                    .andExpect(jsonPath("$.historial[3].estadoAnterior").value("ENTREVISTA"))
                    .andExpect(jsonPath("$.historial[3].estadoNuevo").value("RECHAZADA"));
        }

        @Test
        void anOfferThatNoLongerExistsIsMarkedCaducada() throws Exception {
            long id = crear(ofertaIdeal("https://x.com/1"));
            patchJson("/api/ofertas/" + id + "/estado", "{\"estado\": \"APLICADA\"}").andExpect(status().isOk());
            // The discard reason belongs to DESCARTADA and RECHAZADA only.
            patchJson("/api/ofertas/" + id + "/estado", "{\"estado\": \"CADUCADA\", \"motivoDescarte\": \"x\"}")
                    .andExpect(status().isBadRequest());
            patchJson("/api/ofertas/" + id + "/estado", "{\"estado\": \"CADUCADA\", \"comentario\": \"La página da 404\"}")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.resumen.estado").value("CADUCADA"))
                    .andExpect(jsonPath("$.fechaAplicacion").value(notNullValue()))
                    .andExpect(jsonPath("$.historial[2].estadoAnterior").value("APLICADA"))
                    .andExpect(jsonPath("$.historial[2].estadoNuevo").value("CADUCADA"))
                    .andExpect(jsonPath("$.historial[2].comentario").value("La página da 404"));

            // Out of the default queue, still kept, and listed with its own filter.
            getUrl("/api/ofertas/cola").andExpect(jsonPath("$", hasSize(0)));
            getUrl("/api/ofertas/cola?estado=CADUCADA").andExpect(jsonPath("$", hasSize(1)));
            assertThat(contar("ofertas")).isEqualTo(1);
        }

        @Test
        void laFechaDeAplicacionNoSeSobrescribe() throws Exception {
            long id = crear(ofertaIdeal("https://x.com/1"));
            patchJson("/api/ofertas/" + id + "/estado", "{\"estado\": \"APLICADA\"}");
            Object primera = jdbc.queryForObject("SELECT fecha_aplicacion FROM ofertas", Object.class);
            patchJson("/api/ofertas/" + id + "/estado", "{\"estado\": \"ENTREVISTA\"}");
            patchJson("/api/ofertas/" + id + "/estado", "{\"estado\": \"APLICADA\"}");
            assertThat(jdbc.queryForObject("SELECT fecha_aplicacion FROM ofertas", Object.class)).isEqualTo(primera);
        }

        @Test
        void rechazaCambiosInvalidos() throws Exception {
            long lista = crear(ofertaIdeal("https://x.com/1"));
            long detectada = crear(oferta("https://x.com/2", "B", "Desarrollador Java", "Java en Barcelona", "Barcelona"));

            patchJson("/api/ofertas/" + lista + "/estado", "{\"estado\": \"LISTA_PARA_REVISAR\"}")
                    .andExpect(status().isConflict());
            patchJson("/api/ofertas/" + detectada + "/estado", "{\"estado\": \"LISTA_PARA_REVISAR\"}")
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.detail", containsString(">= 90")));
            patchJson("/api/ofertas/" + lista + "/estado", "{\"estado\": \"APLICADA\", \"motivoDescarte\": \"x\"}")
                    .andExpect(status().isBadRequest());
            patchJson("/api/ofertas/" + lista + "/estado", "{\"estado\": \"INVENTADO\"}").andExpect(status().isBadRequest());
            patchJson("/api/ofertas/999/estado", "{\"estado\": \"APLICADA\"}").andExpect(status().isNotFound());

            assertThat(contar("historial_estados")).isEqualTo(2);
        }

        @Test
        void noSePuedeBorrarNada() throws Exception {
            long id = crear(ofertaIdeal("https://x.com/1"));
            comoAdmin(delete("/api/ofertas/" + id)).andExpect(status().isMethodNotAllowed());
            assertThat(contar("ofertas")).isEqualTo(1);
        }

        @Test
        void detalleDeOfertaInexistente() throws Exception {
            getUrl("/api/ofertas/12345").andExpect(status().isNotFound());
        }
    }
}
