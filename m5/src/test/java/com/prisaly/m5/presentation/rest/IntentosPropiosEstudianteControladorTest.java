package com.prisaly.m5.presentation.rest;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.prisaly.m4.api.ConsultaProgramacionNoDisponibleException;
import com.prisaly.m5.application.OperacionesParticipacion;
import com.prisaly.m5.application.acceso.AccesoProtegidoParticipacion;
import com.prisaly.m5.application.acceso.ControlAccesoIntentos;
import com.prisaly.m5.application.acceso.IdentificadorEstudiante;
import com.prisaly.m5.application.acceso.Titularidad;
import com.prisaly.m5.application.ExpedienteNoDisponibleException;
import com.prisaly.m5.application.fase.FaseAcademica;
import com.prisaly.m5.application.port.ConsultaIntentosPropios;
import com.prisaly.m5.application.port.ConvocatoriasPropias;
import com.prisaly.m5.application.servicio.ConsultarIntentosPropiosServicio;
import com.prisaly.m5.domain.intento.EstadoIntento;
import com.prisaly.m5.domain.intento.MotivoFinalizacion;
import com.prisaly.m5.presentation.ManejadorErroresM5;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.hamcrest.Matchers;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** DC-CIERRE-F1-01 C2a: forma HTTP del contrato ratificado y errores. */
class IntentosPropiosEstudianteControladorTest {

    static final Instant T = Instant.parse("2026-12-02T15:10:00Z");
    final UUID conv = UUID.randomUUID();
    final UUID sesion = UUID.randomUUID();
    final UUID finalizado = UUID.randomUUID();
    final UUID enCurso = UUID.randomUUID();

    MockMvc mvc(Optional<IdentificadorEstudiante> identidad, ConvocatoriasPropias convocatorias,
            List<ConsultaIntentosPropios.Fila> filas) {
        var servicio = new ConsultarIntentosPropiosServicio(convocatorias,
                c -> new ConsultaIntentosPropios.Lectura(T, filas), accion -> accion.get());
        var proxy = new AccesoProtegidoParticipacion(new ControlAccesoIntentos(() -> identidad, (i, e) -> Titularidad.AJENO),
                Mockito.mock(OperacionesParticipacion.class), (i, e) -> { throw new AssertionError(); }, Supplier::get, false,
                servicio::consultar, (i, e) -> { throw new ExpedienteNoDisponibleException(); }, Supplier::get);
        return MockMvcBuilders.standaloneSetup(new IntentosPropiosEstudianteControlador(proxy))
                .setControllerAdvice(new ManejadorErroresM5()).build();
    }

    Optional<IdentificadorEstudiante> yo() {
        return Optional.of(new IdentificadorEstudiante(UUID.randomUUID().toString()));
    }

    @Test
    void publicaLosCamposDelContratoSinCacheNiDatosDeCalificacion() throws Exception {
        var filas = List.of(
                new ConsultaIntentosPropios.Fila(conv, finalizado, 1, EstadoIntento.FINALIZADO,
                        Optional.of(MotivoFinalizacion.ENTREGA_ESTUDIANTE), Optional.of(FaseAcademica.CUESTIONARIO),
                        T.minusSeconds(900), T.plusSeconds(900), Optional.of(T.minusSeconds(60))),
                new ConsultaIntentosPropios.Fila(conv, enCurso, 2, EstadoIntento.EN_CURSO, Optional.empty(),
                        Optional.of(FaseAcademica.SIN_FASES), T.minusSeconds(30), T.plusSeconds(1800), Optional.empty()));
        mvc(yo(), e -> List.of(new ConvocatoriasPropias.Convocatoria(conv, sesion)), filas)
                .perform(get("/v1/estudiantes/intentos"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.ahoraServidor").exists())
                .andExpect(jsonPath("$.intentos.length()").value(2))
                .andExpect(jsonPath("$.intentos[0].idConvocatoria").value(conv.toString()))
                .andExpect(jsonPath("$.intentos[0].idSesion").value(sesion.toString()))
                .andExpect(jsonPath("$.intentos[0].idIntento").value(finalizado.toString()))
                .andExpect(jsonPath("$.intentos[0].numeroIntento").value(1))
                .andExpect(jsonPath("$.intentos[0].estado").value("Finalizado"))
                .andExpect(jsonPath("$.intentos[0].motivoFinalizacion").value("ENTREGA_ESTUDIANTE"))
                .andExpect(jsonPath("$.intentos[0].fase").value("CUESTIONARIO"))
                .andExpect(jsonPath("$.intentos[0].fin").exists())
                .andExpect(jsonPath("$.intentos[1].estado").value("EnCurso"))
                .andExpect(jsonPath("$.intentos[1].numeroIntento").value(2))
                .andExpect(jsonPath("$.intentos[1].fase").value("SIN_FASES"))
                .andExpect(jsonPath("$.intentos[1].motivoFinalizacion").value(Matchers.nullValue()))
                .andExpect(jsonPath("$.intentos[1].fin").value(Matchers.nullValue()))
                .andExpect(jsonPath("$.intentos[0].calificacion").doesNotExist())
                .andExpect(jsonPath("$.intentos[0].respuestas").doesNotExist())
                .andExpect(jsonPath("$.intentos[0].elegible").doesNotExist());
    }

    @Test
    void fasesDesactivadasPublicanFaseNullSinError() throws Exception {
        var fila = new ConsultaIntentosPropios.Fila(conv, enCurso, 1, EstadoIntento.EN_CURSO, Optional.empty(),
                Optional.empty(), T, T.plusSeconds(60), Optional.empty());
        mvc(yo(), e -> List.of(new ConvocatoriasPropias.Convocatoria(conv, sesion)), List.of(fila))
                .perform(get("/v1/estudiantes/intentos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.intentos[0].fase").value(Matchers.nullValue()));
    }

    @Test
    void sinIntentosRespondeListaVacia() throws Exception {
        mvc(yo(), e -> List.of(), List.of()).perform(get("/v1/estudiantes/intentos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.intentos").isEmpty());
    }

    @Test
    void credencialQueNoEsDeEstudianteDa403() throws Exception {
        mvc(Optional.empty(), e -> { throw new AssertionError("no debe consultar M4"); }, List.of())
                .perform(get("/v1/estudiantes/intentos"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("STUDENT_IDENTITY_UNAVAILABLE"));
    }

    @Test
    void sinConsultaDeProgramacionDa503() throws Exception {
        mvc(yo(), e -> { throw new ConsultaProgramacionNoDisponibleException(); }, List.of())
                .perform(get("/v1/estudiantes/intentos"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value(ConsultaProgramacionNoDisponibleException.CODIGO));
    }
}
