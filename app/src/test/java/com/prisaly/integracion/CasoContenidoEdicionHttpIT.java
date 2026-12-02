package com.prisaly.integracion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.prisaly.PrisalyApplication;
import com.prisaly.m1.application.service.IdentityCatalogService;
import com.prisaly.m1.domain.model.Usuario;
import com.prisaly.m1.presentation.PersonalAuthorizationController;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

/**
 * DC-CIERRE-FUNCIONAL-04 (bloque 1): edición, eliminación, cambio de respuesta correcta y reordenamiento de preguntas y
 * opciones de un caso en borrador, sobre la composición productiva (M1 real, ETag fuerte, PostgreSQL 16.15 y triggers
 * F3-03). Selección única: la correcta se traslada, nunca se duplica; el contenido publicado sigue protegido.
 */
@SpringBootTest(classes = PrisalyApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class CasoContenidoEdicionHttpIT {
    @Container
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16.15");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.jpa.properties.hibernate.globally_quoted_identifiers", () -> "true");
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("prisaly.cors.allowed-origins", () -> "http://localhost:4200");
    }

    @LocalServerPort
    int port;
    @Autowired
    IdentityCatalogService catalog;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    ObjectMapper objectMapper;
    final HttpClient http = HttpClient.newHttpClient();

    private record Base(String token, UUID caso, UUID escenario, UUID p1, UUID p2, UUID o1, UUID o2, UUID o3, String etag) { }

    @Test
    void editaEnunciadoAyudaYOpcionesYTrasladaLaCorrectaSinDuplicarla() throws Exception {
        Base b = base("edicion.contenido@prisaly.test");
        var q = send(b.token(), "PATCH", b.caso() + "/preguntas/" + b.p1(), b.etag(),
                "{\"enunciado\":\"Enunciado editado\",\"textoAyuda\":\"Ayuda\"}");
        assertEquals(200, q.statusCode(), q.body());
        String etag = nuevoEtag(q, b.etag());
        assertEquals("Enunciado editado", jdbc.queryForObject("SELECT \"enunciado\" FROM \"Pregunta\" WHERE \"idPregunta\"=?", String.class, b.p1()));
        assertEquals("Ayuda", jdbc.queryForObject("SELECT \"textoAyuda\" FROM \"Pregunta\" WHERE \"idPregunta\"=?", String.class, b.p1()));

        var o = send(b.token(), "PATCH", b.caso() + "/opciones/" + b.o2(), etag, "{\"texto\":\"Nuevo texto\",\"explicacion\":\"Nueva explicación\"}");
        assertEquals(200, o.statusCode(), o.body());
        etag = nuevoEtag(o, etag);
        assertEquals("Nueva explicación", jdbc.queryForObject("SELECT \"explicacion\" FROM \"OpcionRespuesta\" WHERE \"idOpcion\"=?", String.class, b.o2()));

        // o1 era la correcta: marcar o2 la traslada en la misma transacción (índice ux_opcion_max_una_correcta intacto).
        var c = send(b.token(), "PATCH", b.caso() + "/opciones/" + b.o2(), etag, "{\"esCorrecta\":true}");
        assertEquals(200, c.statusCode(), c.body());
        etag = nuevoEtag(c, etag);
        assertEquals(List.of(b.o2()), jdbc.queryForList("SELECT \"idOpcion\" FROM \"OpcionRespuesta\" WHERE \"idPregunta\"=? AND \"esCorrecta\"", UUID.class, b.p1()));

        // esCorrecta=false, campos vacíos o desconocidos: 400 sin cambios.
        for (String cuerpo : List.of("{\"esCorrecta\":false}", "{}", "{\"texto\":\"  \"}", "{\"orden\":3}")) {
            assertEquals(400, send(b.token(), "PATCH", b.caso() + "/opciones/" + b.o1(), etag, cuerpo).statusCode(), cuerpo);
        }
        assertEquals(412, send(b.token(), "PATCH", b.caso() + "/preguntas/" + b.p1(), b.etag(), "{\"enunciado\":\"X\"}").statusCode());
        assertEquals(428, send(b.token(), "PATCH", b.caso() + "/preguntas/" + b.p1(), null, "{\"enunciado\":\"X\"}").statusCode());
        assertEquals(404, send(b.token(), "PATCH", b.caso() + "/opciones/" + UUID.randomUUID(), etag, "{\"texto\":\"X\"}").statusCode());
    }

    @Test
    void reordenaPreguntasYOpcionesYEliminaConSusDependencias() throws Exception {
        Base b = base("orden.contenido@prisaly.test");
        var rq = send(b.token(), "PUT", b.caso() + "/escenarios/" + b.escenario() + "/preguntas/orden", b.etag(),
                "{\"orden\":[\"" + b.p2() + "\",\"" + b.p1() + "\"]}");
        assertEquals(200, rq.statusCode(), rq.body());
        String etag = nuevoEtag(rq, b.etag());
        assertEquals(1, jdbc.queryForObject("SELECT \"orden\" FROM \"Pregunta\" WHERE \"idPregunta\"=?", Integer.class, b.p2()));
        assertEquals(2, jdbc.queryForObject("SELECT \"orden\" FROM \"Pregunta\" WHERE \"idPregunta\"=?", Integer.class, b.p1()));

        var ro = send(b.token(), "PUT", b.caso() + "/preguntas/" + b.p1() + "/opciones/orden", etag,
                "{\"orden\":[\"" + b.o3() + "\",\"" + b.o1() + "\",\"" + b.o2() + "\"]}");
        assertEquals(200, ro.statusCode(), ro.body());
        etag = nuevoEtag(ro, etag);
        assertEquals(List.of(b.o3(), b.o1(), b.o2()), jdbc.queryForList(
                "SELECT \"idOpcion\" FROM \"OpcionRespuesta\" WHERE \"idPregunta\"=? ORDER BY \"orden\"", UUID.class, b.p1()));

        // Un orden incompleto o con elementos ajenos se rechaza sin tocar nada.
        var incompleto = send(b.token(), "PUT", b.caso() + "/preguntas/" + b.p1() + "/opciones/orden", etag,
                "{\"orden\":[\"" + b.o1() + "\",\"" + b.o2() + "\"]}");
        assertEquals(409, incompleto.statusCode(), incompleto.body());
        assertTrue(incompleto.body().contains("ORDER_SET_MISMATCH"), incompleto.body());
        assertEquals(400, send(b.token(), "PUT", b.caso() + "/preguntas/" + b.p1() + "/opciones/orden", etag,
                "{\"orden\":[\"" + b.o1() + "\",\"" + b.o1() + "\"]}").statusCode());

        var eo = send(b.token(), "DELETE", b.caso() + "/opciones/" + b.o3(), etag, null);
        assertEquals(200, eo.statusCode(), eo.body());
        etag = nuevoEtag(eo, etag);
        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM \"OpcionRespuesta\" WHERE \"idPregunta\"=?", Integer.class, b.p1()));

        // La pregunta asociada a la rúbrica se elimina con sus opciones y su asociación; la rúbrica permanece.
        var rubrica = send(b.token(), "PUT", b.caso() + "/rubrica", etag,
                "{\"nombre\":\"R\",\"criterios\":[{\"id\":\"c1\",\"descripcion\":\"D\",\"puntaje\":1}],"
                        + "\"preguntas\":[{\"idPregunta\":\"" + b.p1() + "\",\"valorPregunta\":1.00,\"criterio\":\"c1\"}]}");
        assertEquals(200, rubrica.statusCode(), rubrica.body());
        etag = nuevoEtag(rubrica, etag);
        var ep = send(b.token(), "DELETE", b.caso() + "/preguntas/" + b.p1(), etag, null);
        assertEquals(200, ep.statusCode(), ep.body());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM \"Pregunta\" WHERE \"idPregunta\"=?", Integer.class, b.p1()));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM \"OpcionRespuesta\" WHERE \"idPregunta\"=?", Integer.class, b.p1()));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM \"RubricaPregunta\" WHERE \"idPregunta\"=?", Integer.class, b.p1()));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM \"Rubrica\" WHERE \"idCaso\"=?", Integer.class, b.caso()));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM \"Pregunta\" WHERE \"idPregunta\"=?", Integer.class, b.p2()));
    }

    @Test
    void elContenidoPublicadoYElAjenoQuedanProtegidos() throws Exception {
        Base b = base("protegido.contenido@prisaly.test");
        String ajeno = docente("ajeno.edicion@prisaly.test");
        assertEquals(403, send(ajeno, "DELETE", b.caso() + "/preguntas/" + b.p1(), b.etag(), null).statusCode());

        jdbc.update("UPDATE \"Caso\" SET \"estado\"='Publicado' WHERE \"idCaso\"=?", b.caso());
        String etag = etag(b.caso(), b.token());
        for (var intento : List.of(
                new String[] {"DELETE", b.caso() + "/preguntas/" + b.p1(), null},
                new String[] {"PATCH", b.caso() + "/opciones/" + b.o2(), "{\"esCorrecta\":true}"},
                new String[] {"PATCH", b.caso() + "/preguntas/" + b.p1(), "{\"enunciado\":\"X\"}"},
                new String[] {"PUT", b.caso() + "/escenarios/" + b.escenario() + "/preguntas/orden",
                        "{\"orden\":[\"" + b.p2() + "\",\"" + b.p1() + "\"]}"})) {
            var r = send(b.token(), intento[0], intento[1], etag, intento[2]);
            assertEquals(409, r.statusCode(), intento[1] + " " + r.body());
        }
        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM \"Pregunta\" WHERE \"idEscenario\"=?", Integer.class, b.escenario()));
        assertEquals(List.of(b.o1()), jdbc.queryForList("SELECT \"idOpcion\" FROM \"OpcionRespuesta\" WHERE \"idPregunta\"=? AND \"esCorrecta\"", UUID.class, b.p1()));
    }

    /** Caso en borrador con un escenario, dos preguntas y tres opciones en la primera (o1 correcta). */
    private Base base(String correo) throws Exception {
        String token = docente(correo);
        UUID caso = crearCaso(token);
        UUID escenario = UUID.randomUUID(), p1 = UUID.randomUUID(), p2 = UUID.randomUUID();
        UUID o1 = UUID.randomUUID(), o2 = UUID.randomUUID(), o3 = UUID.randomUUID();
        String etag = etag(caso, token);
        etag = crear(token, caso + "/escenarios", etag, "{\"idEscenario\":\"" + escenario + "\",\"titulo\":\"E\",\"orden\":1}");
        etag = crear(token, caso + "/escenarios/" + escenario + "/preguntas", etag, "{\"idPregunta\":\"" + p1 + "\",\"enunciado\":\"P1\",\"orden\":1}");
        etag = crear(token, caso + "/escenarios/" + escenario + "/preguntas", etag, "{\"idPregunta\":\"" + p2 + "\",\"enunciado\":\"P2\",\"orden\":2}");
        int orden = 1;
        for (UUID o : List.of(o1, o2, o3)) {
            etag = crear(token, caso + "/preguntas/" + p1 + "/opciones", etag, "{\"idOpcion\":\"" + o + "\",\"texto\":\"T" + orden
                    + "\",\"esCorrecta\":" + (o == o1) + ",\"explicacion\":\"E\",\"orden\":" + orden++ + "}");
        }
        return new Base(token, caso, escenario, p1, p2, o1, o2, o3, etag);
    }

    private String crear(String token, String path, String etag, String body) throws Exception {
        var r = send(token, "POST", path, etag, body);
        assertEquals(201, r.statusCode(), r.body());
        return r.headers().firstValue("ETag").orElseThrow();
    }

    private static String nuevoEtag(HttpResponse<String> r, String anterior) {
        String etag = r.headers().firstValue("ETag").orElseThrow();
        assertTrue(!etag.equals(anterior), "Cada cambio devuelve un ETag nuevo");
        return etag;
    }

    private HttpResponse<String> send(String token, String method, String path, String ifMatch, String body) throws Exception {
        var request = HttpRequest.newBuilder(uri("/v1/casos/" + path)).header("Authorization", "Bearer " + token)
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        if (body != null) { request.header("Content-Type", "application/json"); }
        if (ifMatch != null) { request.header("If-Match", ifMatch); }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private String etag(UUID caso, String token) throws Exception {
        var r = http.send(HttpRequest.newBuilder(uri("/v1/casos/" + caso)).header("Authorization", "Bearer " + token).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, r.statusCode(), r.body());
        return r.headers().firstValue("ETag").orElseThrow();
    }

    private UUID crearCaso(String token) throws Exception {
        UUID caso = UUID.randomUUID();
        var r = http.send(HttpRequest.newBuilder(uri("/v1/casos")).header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"idCaso\":\"" + caso + "\",\"titulo\":\"Caso\",\"tiempoEstimadoSegundos\":300}")).build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(201, r.statusCode(), r.body());
        return caso;
    }

    private String docente(String correo) throws Exception {
        String rol = "Rol-" + UUID.randomUUID().toString().substring(0, 8);
        catalog.createRole(rol, "Docente");
        Usuario user = catalog.registerUser("Docente", correo, "Fixture#Clave-2026", rol);
        if (!catalog.existeRolAdministrador()) { catalog.createRole(IdentityCatalogService.ROL_ADMINISTRADOR, "Fixture"); }
        UUID asignador = catalog.registerUser("Asignador", "asignador." + correo, "Fixture#Clave-2026",
                IdentityCatalogService.ROL_ADMINISTRADOR).getIdUsuario();
        catalog.assignPermission(user.getIdUsuario(), permiso(PersonalAuthorizationController.PERMISSION_CREAR_CASO), asignador);
        catalog.assignPermission(user.getIdUsuario(), permiso("CONSULTAR_CASO"), asignador);
        catalog.assignPermission(user.getIdUsuario(), permiso("MODIFICAR_CASO"), asignador);
        var login = http.send(HttpRequest.newBuilder(uri("/v1/personal/autenticar")).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"correo\":\"" + correo + "\",\"password\":\"Fixture#Clave-2026\"}")).build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, login.statusCode(), login.body());
        return objectMapper.readTree(login.body()).get("accessToken").asText();
    }

    private Integer permiso(String codigo) {
        var existentes = jdbc.queryForList("SELECT \"idPermiso\" FROM \"Permiso\" WHERE \"codigo\" = ?", Integer.class, codigo);
        return existentes.isEmpty() ? catalog.createPermission(codigo, codigo, null).getIdPermiso() : existentes.get(0);
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + "/api" + path);
    }
}
