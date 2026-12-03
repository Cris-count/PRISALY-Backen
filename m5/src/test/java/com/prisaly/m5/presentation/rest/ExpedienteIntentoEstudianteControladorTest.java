package com.prisaly.m5.presentation.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.prisaly.m3.api.TituloCasoEstudiantilPort;
import com.prisaly.m4.api.ConsultaProgramacionNoDisponibleException;
import com.prisaly.m4.api.ContextoProgramacion;
import com.prisaly.m4.api.ProgramacionParticipacionPort;
import com.prisaly.m5.application.OperacionesParticipacion;
import com.prisaly.m5.application.acceso.AccesoProtegidoParticipacion;
import com.prisaly.m5.application.acceso.ControlAccesoIntentos;
import com.prisaly.m5.application.acceso.IdentificadorEstudiante;
import com.prisaly.m5.application.acceso.Titularidad;
import com.prisaly.m5.application.port.RepositorioIntentos;
import com.prisaly.m5.infrastructure.contenido.TituloExpedienteDesdeM3;
import com.prisaly.m5.presentation.ManejadorErroresM5;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/** DC-CIERRE-F1-01 C1: expediente inicial con solo idIntento y título, misma autorización que /contenido. */
class ExpedienteIntentoEstudianteControladorTest {

    static final Instant T = Instant.parse("2026-12-02T15:10:00Z");
    static final String TITULO = "Herida en urgencias: cadena de custodia (UX-03)";
    final UUID estudiante = UUID.randomUUID();
    final UUID intento = UUID.randomUUID();
    final UUID convocatoria = UUID.randomUUID();
    final UUID caso = UUID.randomUUID();
    final List<UUID> casosConsultados = new ArrayList<>();
    int transacciones;

    ContextoProgramacion contexto(UUID titular) {
        return new ContextoProgramacion(convocatoria, titular, UUID.randomUUID(), caso, "EnCurso", "Autorizado",
                Optional.empty(), "Publicado", true, T, T.plusSeconds(3600), Optional.of(T), Optional.empty(),
                Duration.ofMinutes(30), Duration.ofMinutes(10), T);
    }

    RepositorioIntentos repositorio() {
        RepositorioIntentos r = Mockito.mock(RepositorioIntentos.class);
        Mockito.when(r.vinculo(Mockito.any())).thenReturn(
                Optional.of(new RepositorioIntentos.VinculoParticipacion(UUID.randomUUID(), convocatoria)));
        return r;
    }

    ProgramacionParticipacionPort m4(Optional<ContextoProgramacion> contexto) {
        ProgramacionParticipacionPort p = Mockito.mock(ProgramacionParticipacionPort.class);
        Mockito.when(p.consultarConvocatoria(convocatoria, estudiante)).thenReturn(contexto);
        return p;
    }

    TituloCasoEstudiantilPort m3(Optional<String> titulo) {
        return id -> {
            casosConsultados.add(id);
            return titulo;
        };
    }

    MockMvc mvc(Optional<IdentificadorEstudiante> identidad, Titularidad titularidad, ProgramacionParticipacionPort m4,
            TituloCasoEstudiantilPort m3) {
        var control = new ControlAccesoIntentos(() -> identidad, (i, e) -> titularidad);
        var proxy = new AccesoProtegidoParticipacion(control, Mockito.mock(OperacionesParticipacion.class),
                (i, e) -> { throw new AssertionError(); }, Supplier::get, false,
                e -> { throw new AssertionError(); }, new TituloExpedienteDesdeM3(repositorio(), m4, m3),
                accion -> { transacciones++; return accion.get(); });
        return MockMvcBuilders.standaloneSetup(new ExpedienteIntentoEstudianteControlador(proxy))
                .setControllerAdvice(new ManejadorErroresM5()).build();
    }

    Optional<IdentificadorEstudiante> yo() {
        return Optional.of(new IdentificadorEstudiante(estudiante.toString()));
    }

    String ruta() {
        return "/v1/estudiantes/intentos/" + intento + "/expediente";
    }

    @Test
    void titularRecibeExactamenteIdIntentoYTituloSinCache() throws Exception {
        String cuerpo = mvc(yo(), Titularidad.PROPIO, m4(Optional.of(contexto(estudiante))), m3(Optional.of(TITULO)))
                .perform(get(ruta()))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.idIntento").value(intento.toString()))
                .andExpect(jsonPath("$.titulo").value(TITULO))
                .andReturn().getResponse().getContentAsString();
        Map<String, Object> json = new ObjectMapper().readValue(cuerpo, new TypeReference<Map<String, Object>>() { });
        assertThat(json.keySet()).containsExactlyInAnyOrder("idIntento", "titulo");
        assertThat(casosConsultados).containsExactly(caso);
        assertThat(transacciones).isEqualTo(1);
    }

    @Test
    void intentoAjenoRecibeElMismoRechazoQueContenidoSinLeerElCaso() throws Exception {
        mvc(yo(), Titularidad.AJENO, m4(Optional.of(contexto(estudiante))), m3(Optional.of(TITULO)))
                .perform(get(ruta()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        assertThat(casosConsultados).isEmpty();
    }

    @Test
    void intentoInexistenteDa404IntentoNoEncontrado() throws Exception {
        mvc(yo(), Titularidad.INEXISTENTE, m4(Optional.empty()), m3(Optional.of(TITULO)))
                .perform(get(ruta()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INTENTO_NO_ENCONTRADO"));
    }

    @Test
    void sinIdentidadEstudiantilDa403() throws Exception {
        mvc(Optional.empty(), Titularidad.PROPIO, m4(Optional.of(contexto(estudiante))), m3(Optional.of(TITULO)))
                .perform(get(ruta()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("STUDENT_IDENTITY_UNAVAILABLE"));
        assertThat(casosConsultados).isEmpty();
    }

    @Test
    void casoSinTituloPublicableDa404ExpedienteNoDisponible() throws Exception {
        mvc(yo(), Titularidad.PROPIO, m4(Optional.of(contexto(estudiante))), m3(Optional.empty()))
                .perform(get(ruta()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("EXPEDIENTE_NO_DISPONIBLE"));
    }

    @Test
    void sinProgramacionDeM4ParaLaConvocatoriaDa404ExpedienteNoDisponible() throws Exception {
        mvc(yo(), Titularidad.PROPIO, m4(Optional.empty()), m3(Optional.of(TITULO)))
                .perform(get(ruta()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("EXPEDIENTE_NO_DISPONIBLE"));
        assertThat(casosConsultados).isEmpty();
    }

    @Test
    void contextoDeOtroEstudianteEsInconsistenteYNoDevuelveTitulo() throws Exception {
        mvc(yo(), Titularidad.PROPIO, m4(Optional.of(contexto(UUID.randomUUID()))), m3(Optional.of(TITULO)))
                .perform(get(ruta()))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("ERROR_INTERNO"));
        assertThat(casosConsultados).isEmpty();
    }

    @Test
    void consultaDeProgramacionNoDisponibleDa503() throws Exception {
        ProgramacionParticipacionPort caido = Mockito.mock(ProgramacionParticipacionPort.class);
        Mockito.when(caido.consultarConvocatoria(Mockito.any(), Mockito.any()))
                .thenThrow(new ConsultaProgramacionNoDisponibleException());
        mvc(yo(), Titularidad.PROPIO, caido, m3(Optional.of(TITULO)))
                .perform(get(ruta()))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void elDtoNoTieneCamposReservados() {
        assertThat(ExpedienteIntentoEstudianteControlador.ExpedienteInicialResponse.class.getRecordComponents())
                .extracting(c -> c.getName()).containsExactly("idIntento", "titulo");
    }
}
