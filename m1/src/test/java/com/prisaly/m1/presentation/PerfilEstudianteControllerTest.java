package com.prisaly.m1.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import tools.jackson.databind.ObjectMapper;
import com.prisaly.m1.api.IdentityDomainException;
import com.prisaly.m1.application.port.AuthenticatedStudent;
import com.prisaly.m1.application.port.UsuarioRepositorioPort;
import com.prisaly.m1.application.service.DenyingStudentAccessService;
import com.prisaly.m1.application.service.PerfilEstudianteService;
import com.prisaly.m1.domain.model.Rol;
import com.prisaly.m1.domain.model.Usuario;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** DC-CIERRE-F1-01 C3 at MVC level; the student cookie boundary is the APP security chain (HTTP IT). */
class PerfilEstudianteControllerTest {

    private static final UUID USUARIO = UUID.fromString("0f6a3c1e-2b7d-4c51-9d8e-1a2b3c4d5e6f");
    private static final UUID ESTUDIANTE = UUID.fromString("7a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d");

    private final List<UUID> consultados = new ArrayList<>();

    private static <T> ObjectProvider<T> proveedor(Supplier<T> s) {
        return new ObjectProvider<>() {
            @Override public T getObject(Object... args) { return s.get(); }
            @Override public T getIfAvailable() { return s.get(); }
            @Override public T getIfUnique() { return s.get(); }
            @Override public T getObject() { return s.get(); }
        };
    }

    private MockMvc mvc(PerfilEstudianteService servicio, boolean habilitado) {
        return MockMvcBuilders.standaloneSetup(new PerfilEstudianteController(proveedor(() -> servicio), habilitado))
                .setControllerAdvice(new IdentityExceptionHandler()).build();
    }

    private PerfilEstudianteService servicio(Supplier<AuthenticatedStudent> identidad, Optional<Usuario> usuario) {
        UsuarioRepositorioPort usuarios = Mockito.mock(UsuarioRepositorioPort.class);
        Mockito.when(usuarios.buscarPorId(Mockito.any())).thenAnswer(inv -> {
            consultados.add(inv.getArgument(0));
            return usuario;
        });
        return new PerfilEstudianteService(identidad::get, usuarios);
    }

    private static Usuario cuenta() {
        return new Usuario(USUARIO, new Rol(3, "Estudiante", "Estudiante"), "Estudiante sintético UX-03",
                "estudiante.ux03.dc@prisaly.test", "hash-no-expuesto", "Activo", OffsetDateTime.now(), OffsetDateTime.now());
    }

    @Test
    void titularConSesionRecibeSoloNombreYCorreoSinCache() throws Exception {
        var mvc = mvc(servicio(() -> new AuthenticatedStudent(USUARIO, ESTUDIANTE), Optional.of(cuenta())), true);
        String cuerpo = mvc.perform(get("/v1/estudiantes/me"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.nombre").value("Estudiante sintético UX-03"))
                .andExpect(jsonPath("$.correo").value("estudiante.ux03.dc@prisaly.test"))
                .andReturn().getResponse().getContentAsString();
        Map<String, Object> json = new ObjectMapper().readValue(cuerpo, new tools.jackson.core.type.TypeReference<Map<String, Object>>() { });
        assertThat(json.keySet()).containsExactlyInAnyOrder("nombre", "correo");
        assertThat(cuerpo).doesNotContain(USUARIO.toString(), ESTUDIANTE.toString(), "hash-no-expuesto", "Activo");
        assertThat(consultados).containsExactly(USUARIO);
    }

    @Test
    void ningunParametroCambiaLaCuentaConsultada() throws Exception {
        var mvc = mvc(servicio(() -> new AuthenticatedStudent(USUARIO, ESTUDIANTE), Optional.of(cuenta())), true);
        UUID ajeno = UUID.randomUUID();
        mvc.perform(get("/v1/estudiantes/me").param("idUsuario", ajeno.toString())
                        .param("correo", "otro@prisaly.test"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correo").value("estudiante.ux03.dc@prisaly.test"));
        assertThat(consultados).containsExactly(USUARIO);
    }

    @Test
    void credencialQueNoEsDeEstudianteDa403() throws Exception {
        var mvc = mvc(servicio(() -> {
            throw new IdentityDomainException(DenyingStudentAccessService.CODE_STUDENT_IDENTITY_UNAVAILABLE, "no student");
        }, Optional.of(cuenta())), true);
        mvc.perform(get("/v1/estudiantes/me"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("STUDENT_IDENTITY_UNAVAILABLE"));
        assertThat(consultados).isEmpty();
    }

    @Test
    void cuentaInactivaDa403() throws Exception {
        var mvc = mvc(servicio(() -> {
            throw new IdentityDomainException("USER_INACTIVE", "User account is inactive");
        }, Optional.of(cuenta())), true);
        mvc.perform(get("/v1/estudiantes/me")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("USER_INACTIVE"));
    }

    @Test
    void usuarioInexistenteDa403SinDatos() throws Exception {
        var mvc = mvc(servicio(() -> new AuthenticatedStudent(USUARIO, ESTUDIANTE), Optional.empty()), true);
        mvc.perform(get("/v1/estudiantes/me"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("STUDENT_IDENTITY_UNAVAILABLE"));
    }

    @Test
    void accesoEstudiantilDesactivadoDa501() throws Exception {
        var mvc = mvc(null, false);
        mvc.perform(get("/v1/estudiantes/me"))
                .andExpect(status().isNotImplemented())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.code").value(EstudianteCuentaController.CODE_ESTUDIANTE_ACCESS_PENDING));
    }
}
