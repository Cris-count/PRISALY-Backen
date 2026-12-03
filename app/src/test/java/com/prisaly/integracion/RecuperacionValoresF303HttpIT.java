package com.prisaly.integracion;

import static org.junit.jupiter.api.Assertions.*;

import com.prisaly.PrisalyApplication;
import com.prisaly.m1.application.service.IdentityCatalogService;
import com.prisaly.m1.domain.model.Usuario;
import com.prisaly.m4.infrastructure.config.M4SchemaContract;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * DC-CIERRE-EVALUACION-FINAL-02 over the real APP and a disposable PostgreSQL 16.15 with the QA chain plus V027
 * (contract {@code ...-f303r}). A published, locked case whose rubric lacks the value of p2 (published before M3
 * required values) and a finalized attempt that M6 cannot grade. All data is fictitious ({@code @prisaly.test}).
 */
@SpringBootTest(classes = PrisalyApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RecuperacionValoresF303HttpIT {
    static final String CLAVE = "Fixture#Clave-2026";
    static final String MOTIVO = "Caso publicado antes de exigir valores; el docente fija los que faltan.";
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16.15");
    static { postgres.start(); }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", postgres::getJdbcUrl);
        r.add("spring.datasource.username", postgres::getUsername);
        r.add("spring.datasource.password", postgres::getPassword);
        r.add("spring.flyway.locations", () -> "classpath:db/migration,classpath:db/dd02b-propuesta,classpath:db/m6-propuesta,"
                + "classpath:db/d05-propuesta,classpath:db/dc92-propuesta,classpath:db/sim-integral-propuesta,"
                + "classpath:db/f303r-propuesta");
        r.add("prisaly.m4.schema-contract", () -> M4SchemaContract.V013_INTEGRAL_DC92_SIM_F303R);
        r.add("prisaly.m3.recuperacion-valores.enabled", () -> "true");
        r.add("prisaly.m6.evaluacion.enabled", () -> "true");
        r.add("prisaly.m6.liberacion.enabled", () -> "true");
        r.add("prisaly.cors.allowed-origins", () -> "http://localhost:4200");
    }

    @LocalServerPort int port;
    @Autowired IdentityCatalogService catalog;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @Autowired PlatformTransactionManager transacciones;
    final HttpClient http = HttpClient.newHttpClient();
    UUID admin;

    record Cuenta(UUID id, String token) { }
    record Caso(UUID id, Cuenta docente, UUID rubrica, UUID sesion, UUID p1, UUID p1ok, UUID p1mal, UUID p2, UUID p2ok) { }

    @BeforeEach void administrador() {
        if (!catalog.existeRolAdministrador()) { catalog.createRole(IdentityCatalogService.ROL_ADMINISTRADOR, "Fixture"); }
        admin = catalog.registerUser("Admin", UUID.randomUUID() + "@prisaly.test", CLAVE,
                IdentityCatalogService.ROL_ADMINISTRADOR).getIdUsuario();
    }

    // ─── Tests ───────────────────────────────────────────────────────────────────────────────────────────────────

    @Test void reparacionAutorizadaCompletaSoloLoQueFaltaYDespuesM6EvaluaYLibera() throws Exception {
        Caso c = caso(true);
        UUID intento = finalizado(c, c.p1mal(), c.p2ok());
        String antes = huellaIntento(intento);
        error(evaluar(c, intento), 422, null);

        var estado = get(c, c.docente());
        assertEquals(200, estado.statusCode(), estado.body());
        assertEquals("no-store", estado.headers().firstValue("Cache-Control").orElseThrow());
        JsonNode e = json.readTree(estado.body());
        assertTrue(e.get("elegible").asBoolean(), estado.body());
        assertEquals(1, e.get("preguntasSinValor").size());
        assertEquals(c.p2().toString(), e.get("preguntasSinValor").get(0).get("idPregunta").asString());
        assertEquals(1, e.get("valoresRegistrados").asInt());
        assertEquals(0, new BigDecimal("6.00").compareTo(e.get("totalRegistrado").decimalValue()));
        assertEquals(1, e.get("intentosFinalizados").asInt());
        assertEquals(0, e.get("calificaciones").asLong());
        assertFalse(estado.body().contains(c.p2ok().toString()), "no student answers or options are exposed");
        assertFalse(estado.body().contains(intento.toString()));

        var hecho = post(c, c.docente(), MOTIVO, true, Map.of(c.p2(), "4"));
        assertEquals(200, hecho.statusCode(), hecho.body());
        assertEquals(0, new BigDecimal("10.00").compareTo(json.readTree(hecho.body()).get("totalPuntos").decimalValue()));
        assertEquals(new BigDecimal("6.00"), valor(c, c.p1()));
        assertEquals(new BigDecimal("4.00"), valor(c, c.p2()));
        assertNull(jdbc.queryForObject("SELECT \"criterio\" FROM \"RubricaPregunta\" WHERE \"idPregunta\"=?", String.class, c.p2()));
        var auditoria = jdbc.queryForMap("SELECT \"idDocente\",\"motivo\",\"valores\"::text AS v,\"fechaRecuperacion\""
                + " FROM \"RecuperacionValoresRubrica\" WHERE \"idCaso\"=?", c.id());
        assertEquals(c.docente().id(), auditoria.get("idDocente"));
        assertEquals(MOTIVO, auditoria.get("motivo"));
        assertTrue(auditoria.get("v").toString().contains(c.p2().toString()));
        assertNotNull(auditoria.get("fechaRecuperacion"));
        assertTrue(auditoriaCasos().contains("AUDITORIA_CASO accion=COMPLETAR_VALORES caso=" + c.id() + " usuario="
                + c.docente().id()), "audit log line");
        assertTrue(auditoriaCasos().contains("resultado=EXITOSO"));
        assertEquals(antes, huellaIntento(intento), "attempt and answers are preserved");

        var despues = json.readTree(get(c, c.docente()).body());
        assertFalse(despues.get("elegible").asBoolean());
        assertEquals("RECOVERY_ALREADY_DONE", despues.get("motivoNoElegible").asString());
        assertTrue(despues.get("recuperacionPrevia").has("fecha"));
        error(post(c, c.docente(), MOTIVO, true, Map.of(c.p2(), "5")), 409, "RECOVERY_ALREADY_DONE");
        assertEquals(new BigDecimal("4.00"), valor(c, c.p2()));

        // The usual M6 mechanism: 5 × 4 / 10 = 2.00 over 5; then the teacher releases the grade.
        var nota = evaluar(c, intento);
        assertEquals(201, nota.statusCode(), nota.body());
        assertEquals(0, new BigDecimal("2.00").compareTo(json.readTree(nota.body()).get("valor").decimalValue()), nota.body());
        var liberada = enviar("POST", "/v1/evaluacion/intentos/" + intento + "/liberacion", c.docente().token(), null);
        assertEquals(201, liberada.statusCode(), liberada.body());
        assertEquals(antes, huellaIntento(intento));
        // With a grade, the case can never be recovered again (and it is already done).
        error(post(c, c.docente(), MOTIVO, true, Map.of(c.p2(), "4")), 409, "RECOVERY_ALREADY_DONE");
    }

    @Test void usuariosNoAutorizadosSonRechazadosSinCambios() throws Exception {
        Caso c = caso(true);
        Cuenta otro = docente(true, true);
        Cuenta sinModificar = docente(true, false);
        assertEquals(403, get(c, otro).statusCode());
        error(post(c, otro, MOTIVO, true, Map.of(c.p2(), "4")), 403, "FORBIDDEN");
        error(post(c, sinModificar, MOTIVO, true, Map.of(c.p2(), "4")), 403, "FORBIDDEN");
        assertEquals(401, enviar("POST", "/v1/casos/" + c.id() + "/recuperacion-valores", null, cuerpo(MOTIVO, true,
                Map.of(c.p2(), "4"))).statusCode());
        // The owner who lost MODIFICAR_CASO is also rejected: ownership alone is not enough.
        jdbc.update("DELETE FROM \"UsuarioPermiso\" WHERE \"idUsuario\"=? AND \"idPermiso\"=(SELECT \"idPermiso\" FROM"
                + " \"Permiso\" WHERE \"codigo\"='MODIFICAR_CASO')", c.docente().id());
        error(post(c, c.docente(), MOTIVO, true, Map.of(c.p2(), "4")), 403, "FORBIDDEN");
        assertEquals(0, recuperaciones(c));
        assertEquals(1, valores(c));
        assertTrue(auditoriaCasos().contains("accion=COMPLETAR_VALORES caso=" + c.id() + " usuario=" + otro.id()));
        assertTrue(auditoriaCasos().contains("resultado=RECHAZADO:FORBIDDEN"));
    }

    @Test void noPermiteCambiarValoresExistentesNiValoresInvalidosNiOmitirMotivoOConfirmacion() throws Exception {
        Caso c = caso(true);
        Cuenta d = c.docente();
        error(post(c, d, MOTIVO, true, Map.of(c.p1(), "9")), 409, "RECOVERY_VALUES_MISMATCH");
        error(post(c, d, MOTIVO, true, Map.of(c.p1(), "9", c.p2(), "4")), 409, "RECOVERY_VALUES_MISMATCH");
        error(post(c, d, MOTIVO, true, Map.of(UUID.randomUUID(), "4")), 409, "RECOVERY_VALUES_MISMATCH");
        error(post(c, d, MOTIVO, true, Map.of()), 400, "INVALID_CASE_REQUEST");
        error(post(c, d, MOTIVO, true, Map.of(c.p2(), "0")), 400, "INVALID_CASE_REQUEST");
        error(post(c, d, MOTIVO, true, Map.of(c.p2(), "-1")), 400, "INVALID_CASE_REQUEST");
        error(post(c, d, MOTIVO, true, Map.of(c.p2(), "1.234")), 400, "INVALID_CASE_REQUEST");
        error(post(c, d, "corto", true, Map.of(c.p2(), "4")), 400, "INVALID_CASE_REQUEST");
        error(post(c, d, null, true, Map.of(c.p2(), "4")), 400, "INVALID_CASE_REQUEST");
        error(post(c, d, MOTIVO, false, Map.of(c.p2(), "4")), 400, "INVALID_CASE_REQUEST");
        assertEquals(400, enviar("POST", "/v1/casos/" + c.id() + "/recuperacion-valores", d.token(),
                "{\"motivo\":\"" + MOTIVO + "\",\"confirmacion\":true,\"valores\":[{\"idPregunta\":\"" + c.p2()
                        + "\",\"valorPregunta\":4},{\"idPregunta\":\"" + c.p2() + "\",\"valorPregunta\":5}]}").statusCode());
        assertEquals(0, recuperaciones(c));
        assertEquals(new BigDecimal("6.00"), valor(c, c.p1()));
        assertEquals(1, valores(c));
        // Cases that are not affected are never eligible.
        Caso completo = caso(false);
        assertEquals("RECOVERY_NO_MISSING_VALUES", json.readTree(get(completo, completo.docente()).body())
                .get("motivoNoElegible").asString());
        error(post(completo, completo.docente(), MOTIVO, true, Map.of(completo.p2(), "4")), 409, "RECOVERY_NO_MISSING_VALUES");
        assertEquals(404, get(new Caso(UUID.randomUUID(), d, null, null, null, null, null, null, null), d).statusCode());
    }

    @Test void conCalificacionesDelCasoNoSePuedeReparar() throws Exception {
        Caso c = caso(true);
        UUID intento = finalizado(c, c.p1ok(), c.p2ok());
        jdbc.update("INSERT INTO \"Calificacion\" (\"idCalificacion\",\"idIntento\",\"idRubrica\",\"valor\",\"detalleEvaluacion\")"
                + " VALUES (gen_random_uuid(),?,?,5.00,'{\"fixture\":\"F303R\"}')", intento, c.rubrica());
        JsonNode e = json.readTree(get(c, c.docente()).body());
        assertFalse(e.get("elegible").asBoolean());
        assertEquals("RECOVERY_GRADES_EXIST", e.get("motivoNoElegible").asString());
        assertEquals(1, e.get("calificaciones").asLong());
        error(post(c, c.docente(), MOTIVO, true, Map.of(c.p2(), "4")), 409, "RECOVERY_GRADES_EXIST");
        assertEquals(0, recuperaciones(c));
        assertEquals(1, valores(c));
        // The database refuses it as well, even if the application check were bypassed.
        assertThrows(Exception.class, () -> auditarDirecto(c, c.docente().id(), c.p2(), "4"));
        assertEquals(0, recuperaciones(c));
    }

    @Test void solicitudesConcurrentesProducenUnaSolaReparacion() throws Exception {
        Caso c = caso(true);
        int n = 6;
        var listo = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(n);
        List<Future<Integer>> resultados = new ArrayList<>();
        try {
            for (int i = 0; i < n; i++) {
                String v = (i + 1) + ".00";
                resultados.add(pool.submit(() -> { listo.await(); return post(c, c.docente(), MOTIVO, true, Map.of(c.p2(), v)).statusCode(); }));
            }
            listo.countDown();
            int ok = 0, conflicto = 0;
            for (var f : resultados) {
                int s = f.get(60, TimeUnit.SECONDS);
                if (s == 200) { ok++; } else if (s == 409) { conflicto++; }
            }
            assertEquals(1, ok);
            assertEquals(n - 1, conflicto);
        } finally {
            pool.shutdownNow();
        }
        assertEquals(1, recuperaciones(c));
        assertEquals(2, valores(c));
        String auditado = jdbc.queryForObject("SELECT \"valores\"->>? FROM \"RecuperacionValoresRubrica\" WHERE \"idCaso\"=?",
                String.class, c.p2().toString(), c.id());
        assertEquals(0, new BigDecimal(auditado).compareTo(valor(c, c.p2())), "the stored value is exactly the audited one");
    }

    @Test void f303SigueProtegiendoElContenidoEnLasOperacionesOrdinarias() throws Exception {
        Caso c = caso(true);
        // Ordinary writes on a locked case keep failing.
        assertThrows(Exception.class, () -> jdbc.update("INSERT INTO \"RubricaPregunta\" (\"idRubricaPregunta\",\"idRubrica\","
                + "\"idPregunta\",\"valorPregunta\") VALUES (gen_random_uuid(),?,?,4.00)", c.rubrica(), c.p2()));
        assertThrows(Exception.class, () -> jdbc.update("UPDATE \"RubricaPregunta\" SET \"valorPregunta\"=9 WHERE \"idPregunta\"=?", c.p1()));
        assertThrows(Exception.class, () -> jdbc.update("DELETE FROM \"RubricaPregunta\" WHERE \"idPregunta\"=?", c.p1()));
        assertThrows(Exception.class, () -> jdbc.update("UPDATE \"Pregunta\" SET \"enunciado\"='X' WHERE \"idPregunta\"=?", c.p2()));
        assertThrows(Exception.class, () -> jdbc.update("UPDATE \"OpcionRespuesta\" SET \"esCorrecta\"=false WHERE \"idOpcion\"=?", c.p2ok()));
        assertThrows(Exception.class, () -> jdbc.update("UPDATE \"Rubrica\" SET \"nombre\"='X' WHERE \"idRubrica\"=?", c.rubrica()));
        assertThrows(Exception.class, () -> jdbc.update("UPDATE \"Caso\" SET \"fechaBloqueoAcademico\"=NULL WHERE \"idCaso\"=?", c.id()));
        // The exception is narrow: the audit row of another teacher, a value different from the audited one, or an
        // audit row without its values are all refused by the database.
        Cuenta otro = docente(true, true);
        assertThrows(Exception.class, () -> auditarDirecto(c, otro.id(), c.p2(), "4"));
        assertThrows(Exception.class, () -> new TransactionTemplate(transacciones).executeWithoutResult(t -> {
            insertarAuditoria(c, c.docente().id(), c.p2(), "4");
            jdbc.update("INSERT INTO \"RubricaPregunta\" (\"idRubricaPregunta\",\"idRubrica\",\"idPregunta\",\"valorPregunta\")"
                    + " VALUES (gen_random_uuid(),?,?,7.00)", c.rubrica(), c.p2());
        }));
        assertThrows(Exception.class, () -> new TransactionTemplate(transacciones).executeWithoutResult(t ->
                insertarAuditoria(c, c.docente().id(), c.p2(), "4")));
        assertThrows(Exception.class, () -> new TransactionTemplate(transacciones).executeWithoutResult(t -> {
            insertarAuditoria(c, c.docente().id(), c.p2(), "4");
            jdbc.update("INSERT INTO \"RubricaPregunta\" (\"idRubricaPregunta\",\"idRubrica\",\"idPregunta\",\"valorPregunta\")"
                    + " VALUES (gen_random_uuid(),?,?,4.00)", c.rubrica(), c.p2());
            jdbc.update("UPDATE \"RubricaPregunta\" SET \"valorPregunta\"=9 WHERE \"idPregunta\"=?", c.p1());
        }));
        assertEquals(0, recuperaciones(c));
        assertEquals(1, valores(c));
        assertEquals(new BigDecimal("6.00"), valor(c, c.p1()));
        // After a legitimate recovery the audit row itself is immutable and the new value is protected by F303.
        assertEquals(200, post(c, c.docente(), MOTIVO, true, Map.of(c.p2(), "4")).statusCode());
        assertThrows(Exception.class, () -> jdbc.update("UPDATE \"RecuperacionValoresRubrica\" SET \"motivo\"='Otro motivo distinto' WHERE \"idCaso\"=?", c.id()));
        assertThrows(Exception.class, () -> jdbc.update("DELETE FROM \"RecuperacionValoresRubrica\" WHERE \"idCaso\"=?", c.id()));
        assertThrows(Exception.class, () -> jdbc.update("UPDATE \"RubricaPregunta\" SET \"valorPregunta\"=9 WHERE \"idPregunta\"=?", c.p2()));
        assertThrows(Exception.class, () -> jdbc.update("DELETE FROM \"RubricaPregunta\" WHERE \"idPregunta\"=?", c.p2()));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM pg_trigger WHERE tgname='tr_rubricapregunta_bloqueo_f303'"
                + " AND tgenabled='O'", Integer.class));
    }

    // ─── Fixture ─────────────────────────────────────────────────────────────────────────────────────────────────

    /** Published case, p1 weighted 6.00; p2 without value when {@code faltaP2}. The session locks it (V007). */
    private Caso caso(boolean faltaP2) throws Exception {
        Cuenta d = docente(true, true);
        String s = UUID.randomUUID().toString().substring(0, 8);
        UUID caso = UUID.randomUUID(), escenario = UUID.randomUUID(), rubrica = UUID.randomUUID(), sesion = UUID.randomUUID(),
                p1 = UUID.randomUUID(), p2 = UUID.randomUUID(), p1ok = UUID.randomUUID(), p1mal = UUID.randomUUID(),
                p2ok = UUID.randomUUID();
        jdbc.update("INSERT INTO \"Caso\" (\"idCaso\",\"idDocente\",\"nombre\",\"tiempoEstimadoSegundos\",\"estado\")"
                + " VALUES (?,?,?,600,'Publicado')", caso, d.id(), "Caso F303R " + s);
        jdbc.update("INSERT INTO \"Escenario\" (\"idEscenario\",\"idCaso\",\"orden\",\"activo\") VALUES (?,?,1,true)", escenario, caso);
        jdbc.update("INSERT INTO \"Pregunta\" (\"idPregunta\",\"idEscenario\",\"enunciado\",\"estadoEdicion\",\"orden\",\"visible\")"
                + " VALUES (?,?,'P1','Lista',1,true),(?,?,'P2','Lista',2,true)", p1, escenario, p2, escenario);
        jdbc.update("INSERT INTO \"OpcionRespuesta\" (\"idOpcion\",\"idPregunta\",\"texto\",\"orden\",\"esCorrecta\")"
                + " VALUES (?,?,'1A',1,true),(?,?,'1B',2,false),(?,?,'2A',1,true)", p1ok, p1, p1mal, p1, p2ok, p2);
        jdbc.update("INSERT INTO \"Rubrica\" (\"idRubrica\",\"idCaso\",\"nombre\",\"definicionEvaluacion\")"
                + " VALUES (?,?,?,'{\"fixture\":\"F303R\"}')", rubrica, caso, "Rubrica F303R " + s);
        jdbc.update("INSERT INTO \"RubricaPregunta\" (\"idRubricaPregunta\",\"idRubrica\",\"idPregunta\",\"valorPregunta\")"
                + " VALUES (gen_random_uuid(),?,?,6.00)", rubrica, p1);
        if (!faltaP2) {
            jdbc.update("INSERT INTO \"RubricaPregunta\" (\"idRubricaPregunta\",\"idRubrica\",\"idPregunta\",\"valorPregunta\")"
                    + " VALUES (gen_random_uuid(),?,?,4.00)", rubrica, p2);
        }
        jdbc.update("INSERT INTO \"Sesion\" (\"idSesion\",\"idCaso\",\"idDocenteProgramador\",\"nombreEspacioAcademico\","
                + "\"inicioPrevisto\",\"finPrevisto\",\"tiempoMaximoParticipacionSegundos\") VALUES (?,?,?,'Espacio F303R',"
                + "now()-interval '3 hours',now()+interval '3 hours',3600)", sesion, caso, d.id());
        assertNotNull(jdbc.queryForObject("SELECT \"fechaBloqueoAcademico\" FROM \"Caso\" WHERE \"idCaso\"=?", Object.class, caso));
        return new Caso(caso, d, rubrica, sesion, p1, p1ok, p1mal, p2, p2ok);
    }

    /** Finalized attempt of a new student answering p1 and p2 with the given options. */
    private UUID finalizado(Caso c, UUID opcionP1, UUID opcionP2) {
        String s = UUID.randomUUID().toString().substring(0, 8);
        int rol = Math.abs(UUID.randomUUID().hashCode() % 900_000_000) + 100_000;
        UUID usuario = UUID.randomUUID(), estudiante = UUID.randomUUID(), convocatoria = UUID.randomUUID(),
                participacion = UUID.randomUUID(), intento = UUID.randomUUID();
        jdbc.update("INSERT INTO \"Rol\" (\"idRol\",\"nombre\",\"descripcion\") VALUES (?,?,'Fixture F303R')", rol, "F303R-est-" + s);
        jdbc.update("INSERT INTO \"Usuario\" (\"idUsuario\",\"idRol\",\"nombre\",\"correo\") VALUES (?,?,'Estudiante F303R',?)",
                usuario, rol, "f303r.est." + s + "@prisaly.test");
        jdbc.update("INSERT INTO \"Estudiante\" (\"idEstudiante\",\"idUsuario\") VALUES (?,?)", estudiante, usuario);
        jdbc.update("INSERT INTO \"Convocatoria\" (\"idConvocatoria\",\"idSesion\",\"idEstudiante\") VALUES (?,?,?)",
                convocatoria, c.sesion(), estudiante);
        jdbc.update("INSERT INTO \"Participacion\" (\"idParticipacion\",\"idConvocatoria\") VALUES (?,?)", participacion, convocatoria);
        jdbc.update("INSERT INTO \"Intento\" (\"idIntento\",\"idParticipacion\",\"numeroIntento\",\"inicio\",\"limiteTemporal\","
                + "\"estado\") VALUES (?,?,1,now(),now()+interval '1 hour','EnCurso')", intento, participacion);
        jdbc.update("INSERT INTO \"Respuesta\" (\"idRespuesta\",\"idIntento\",\"idPregunta\",\"idOpcionSeleccionada\")"
                + " VALUES (gen_random_uuid(),?,?,?),(gen_random_uuid(),?,?,?)", intento, c.p1(), opcionP1, intento, c.p2(), opcionP2);
        jdbc.update("UPDATE \"Intento\" SET \"estado\"='Finalizado', \"fin\"=clock_timestamp(), \"motivoFinalizacion\"='ENTREGA_ESTUDIANTE'"
                + " WHERE \"idIntento\"=?", intento);
        return intento;
    }

    private Cuenta docente(boolean consultar, boolean modificar) throws Exception {
        String rol = "RolF303R-" + UUID.randomUUID().toString().substring(0, 8);
        catalog.createRole(rol, "Docente");
        Usuario u = catalog.registerUser("Docente F303R", UUID.randomUUID() + "@prisaly.test", CLAVE, rol);
        if (consultar) { catalog.assignPermission(u.getIdUsuario(), permiso("CONSULTAR_CASO"), admin); }
        if (modificar) { catalog.assignPermission(u.getIdUsuario(), permiso("MODIFICAR_CASO"), admin); }
        var login = http.send(HttpRequest.newBuilder(uri("/v1/personal/autenticar")).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"correo\":\"" + u.getCorreo() + "\",\"password\":\"" + CLAVE + "\"}")).build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, login.statusCode(), login.body());
        return new Cuenta(u.getIdUsuario(), json.readTree(login.body()).get("accessToken").asString());
    }

    private Integer permiso(String codigo) {
        var e = jdbc.queryForList("SELECT \"idPermiso\" FROM \"Permiso\" WHERE \"codigo\" = ?", Integer.class, codigo);
        return e.isEmpty() ? catalog.createPermission(codigo, codigo, null).getIdPermiso() : e.get(0);
    }

    private void insertarAuditoria(Caso c, UUID docente, UUID pregunta, String v) {
        jdbc.update("INSERT INTO \"RecuperacionValoresRubrica\" (\"idRecuperacion\",\"idCaso\",\"idRubrica\",\"idDocente\","
                + "\"motivo\",\"valores\") VALUES (gen_random_uuid(),?,?,?,?,jsonb_build_object(?::text, ?::numeric))",
                c.id(), c.rubrica(), docente, MOTIVO, pregunta.toString(), v);
    }

    /** Audit row plus its exact value inserted straight in SQL, in one transaction. */
    private void auditarDirecto(Caso c, UUID docente, UUID pregunta, String v) {
        new TransactionTemplate(transacciones).executeWithoutResult(t -> {
            insertarAuditoria(c, docente, pregunta, v);
            jdbc.update("INSERT INTO \"RubricaPregunta\" (\"idRubricaPregunta\",\"idRubrica\",\"idPregunta\",\"valorPregunta\")"
                    + " VALUES (gen_random_uuid(),?,?,?::numeric)", c.rubrica(), pregunta, v);
        });
    }

    private String huellaIntento(UUID intento) {
        return jdbc.queryForObject("SELECT i.\"estado\"||'|'||i.\"inicio\"||'|'||i.\"fin\"||'|'||i.\"numeroIntento\"||'|'||"
                + "(SELECT string_agg(r.\"idPregunta\"||':'||r.\"idOpcionSeleccionada\", ',' ORDER BY r.\"idPregunta\")"
                + " FROM \"Respuesta\" r WHERE r.\"idIntento\"=i.\"idIntento\") FROM \"Intento\" i WHERE i.\"idIntento\"=?",
                String.class, intento);
    }

    /** AUDITORIA_CASO goes to its own appender (logback-spring.xml, default directory logs/auditoria). */
    private static String auditoriaCasos() throws Exception {
        Path f = Path.of("logs/auditoria/auditoria-casos.log");
        return Files.exists(f) ? Files.readString(f, StandardCharsets.UTF_8) : "";
    }

    private BigDecimal valor(Caso c, UUID pregunta) {
        return jdbc.queryForObject("SELECT \"valorPregunta\" FROM \"RubricaPregunta\" WHERE \"idRubrica\"=? AND \"idPregunta\"=?",
                BigDecimal.class, c.rubrica(), pregunta);
    }

    private int valores(Caso c) {
        return jdbc.queryForObject("SELECT count(*) FROM \"RubricaPregunta\" WHERE \"idRubrica\"=?", Integer.class, c.rubrica());
    }

    private int recuperaciones(Caso c) {
        return jdbc.queryForObject("SELECT count(*) FROM \"RecuperacionValoresRubrica\" WHERE \"idCaso\"=?", Integer.class, c.id());
    }

    // ─── HTTP ────────────────────────────────────────────────────────────────────────────────────────────────────

    private HttpResponse<String> get(Caso c, Cuenta quien) throws Exception {
        return enviar("GET", "/v1/casos/" + c.id() + "/recuperacion-valores", quien.token(), null);
    }

    private HttpResponse<String> post(Caso c, Cuenta quien, String motivo, boolean confirmacion, Map<UUID, String> valores)
            throws Exception {
        return enviar("POST", "/v1/casos/" + c.id() + "/recuperacion-valores", quien.token(), cuerpo(motivo, confirmacion, valores));
    }

    private HttpResponse<String> evaluar(Caso c, UUID intento) throws Exception {
        return enviar("POST", "/v1/evaluacion/intentos/" + intento, c.docente().token(), "{\"idRubrica\":\"" + c.rubrica() + "\"}");
    }

    private String cuerpo(String motivo, boolean confirmacion, Map<UUID, String> valores) {
        var raiz = json.createObjectNode();
        if (motivo != null) { raiz.put("motivo", motivo); }
        raiz.put("confirmacion", confirmacion);
        var lista = raiz.putArray("valores");
        valores.forEach((k, v) -> lista.addObject().put("idPregunta", k.toString()).put("valorPregunta", new BigDecimal(v)));
        return raiz.toString();
    }

    private HttpResponse<String> enviar(String metodo, String ruta, String token, String cuerpo) throws Exception {
        var b = HttpRequest.newBuilder(uri(ruta)).header("Accept", "application/json");
        if (token != null) { b.header("Authorization", "Bearer " + token); }
        if (cuerpo != null) { b.header("Content-Type", "application/json"); }
        b.method(metodo, cuerpo == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(cuerpo));
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private void error(HttpResponse<String> r, int estado, String codigo) {
        assertEquals(estado, r.statusCode(), r.body());
        if (codigo != null) { assertEquals(codigo, json.readTree(r.body()).get("code").asString(), r.body()); }
    }

    private URI uri(String path) { return URI.create("http://localhost:" + port + "/api" + path); }
}
