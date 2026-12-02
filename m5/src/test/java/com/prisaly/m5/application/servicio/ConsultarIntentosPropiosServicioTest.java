package com.prisaly.m5.application.servicio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.prisaly.m4.api.ConsultaProgramacionNoDisponibleException;
import com.prisaly.m4.api.ContextoProgramacion;
import com.prisaly.m4.api.ProgramacionAutenticadaPort;
import com.prisaly.m5.application.acceso.EstudianteNoIdentificadoException;
import com.prisaly.m5.application.acceso.IdentificadorEstudiante;
import com.prisaly.m5.application.fase.FaseAcademica;
import com.prisaly.m5.application.port.ConsultaIntentosPropios;
import com.prisaly.m5.application.port.ConsultaIntentosPropios.Fila;
import com.prisaly.m5.domain.intento.EstadoIntento;
import com.prisaly.m5.domain.intento.MotivoFinalizacion;
import com.prisaly.m5.infrastructure.programacion.ConvocatoriasPropiasDesdeM4;
import com.prisaly.m5.presentation.rest.IntentosPropiosEstudianteControlador;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** DC-CIERRE-F1-01 C2a: composición M1 → M4 → M5 en lectura, sin escrituras ni políticas académicas. */
class ConsultarIntentosPropiosServicioTest {

    static final Instant T = Instant.parse("2026-12-02T15:10:00Z");
    final UUID estudiante = UUID.randomUUID();
    final UUID sesionA = UUID.randomUUID();
    final UUID sesionB = UUID.randomUUID();
    final UUID convA = UUID.randomUUID();
    final UUID convB = UUID.randomUUID();
    final List<Collection<UUID>> consultadas = new ArrayList<>();
    int transacciones;

    ContextoProgramacion contexto(UUID conv, UUID sesion, UUID titular, String autorizacion, Optional<Instant> retiro) {
        return new ContextoProgramacion(conv, titular, sesion, UUID.randomUUID(), "EnCurso", autorizacion, retiro,
                "Publicado", true, T, T.plusSeconds(3600), Optional.of(T), Optional.empty(), Duration.ofMinutes(30),
                Duration.ofMinutes(10), T);
    }

    ProgramacionAutenticadaPort m4(List<ContextoProgramacion> lista) {
        return new ProgramacionAutenticadaPort() {
            public Optional<ContextoProgramacion> consultarSesion(UUID s) { throw new AssertionError(); }
            public Optional<ContextoProgramacion> consultarConvocatoria(UUID c) { throw new AssertionError(); }
            public List<ContextoProgramacion> listarConvocatoriasPropias() { return lista; }
        };
    }

    ConsultarIntentosPropiosServicio servicio(Optional<IdentificadorEstudiante> identidad, ProgramacionAutenticadaPort m4,
            List<Fila> filas) {
        ConsultaIntentosPropios lectura = convocatorias -> {
            consultadas.add(List.copyOf(convocatorias));
            return new ConsultaIntentosPropios.Lectura(T, filas.stream()
                    .filter(f -> convocatorias.contains(f.idConvocatoria())).toList());
        };
        return new ConsultarIntentosPropiosServicio(() -> identidad, new ConvocatoriasPropiasDesdeM4(m4), lectura,
                accion -> { transacciones++; return accion.get(); });
    }

    Fila fila(UUID conv, int numero, EstadoIntento estado, FaseAcademica fase) {
        boolean fin = estado == EstadoIntento.FINALIZADO;
        return new Fila(conv, UUID.randomUUID(), numero, estado,
                fin ? Optional.of(MotivoFinalizacion.ENTREGA_ESTUDIANTE) : Optional.empty(), Optional.ofNullable(fase),
                T.minusSeconds(600), T.plusSeconds(600), fin ? Optional.of(T.minusSeconds(60)) : Optional.empty());
    }

    Optional<IdentificadorEstudiante> yo() {
        return Optional.of(new IdentificadorEstudiante(estudiante.toString()));
    }

    @Test
    void devuelveTodosLosIntentosPropiosConSuSesionYElRelojDelServidor() {
        var primero = fila(convA, 1, EstadoIntento.FINALIZADO, FaseAcademica.CUESTIONARIO);
        var repeticion = fila(convA, 2, EstadoIntento.EN_CURSO, FaseAcademica.EXPLORACION);
        var otro = fila(convB, 1, EstadoIntento.EN_CURSO, FaseAcademica.SIN_FASES);
        var r = servicio(yo(), m4(List.of(contexto(convA, sesionA, estudiante, "Autorizado", Optional.empty()),
                contexto(convB, sesionB, estudiante, "Autorizado", Optional.empty()))),
                List.of(primero, repeticion, otro)).consultar();

        assertThat(r.ahoraServidor()).isEqualTo(T);
        assertThat(r.intentos()).extracting(ConsultarIntentosPropiosServicio.IntentoPropio::idIntento)
                .containsExactly(primero.idIntento(), repeticion.idIntento(), otro.idIntento());
        assertThat(r.intentos()).extracting(ConsultarIntentosPropiosServicio.IntentoPropio::idSesion)
                .containsExactly(sesionA, sesionA, sesionB);
        assertThat(r.intentos()).extracting(ConsultarIntentosPropiosServicio.IntentoPropio::numeroIntento)
                .containsExactly(1, 2, 1);
        assertThat(transacciones).isEqualTo(1);
    }

    @Test
    void convocatoriasRetiradasNoAutorizadasOAjenasNoSeConsultan() {
        UUID retirada = UUID.randomUUID();
        UUID pendiente = UUID.randomUUID();
        UUID ajena = UUID.randomUUID();
        var r = servicio(yo(), m4(List.of(
                        contexto(convA, sesionA, estudiante, "Autorizado", Optional.empty()),
                        contexto(retirada, sesionB, estudiante, "Autorizado", Optional.of(T)),
                        contexto(pendiente, sesionB, estudiante, "Pendiente", Optional.empty()),
                        contexto(ajena, sesionB, UUID.randomUUID(), "Autorizado", Optional.empty()))),
                List.of(fila(convA, 1, EstadoIntento.EN_CURSO, null), fila(retirada, 1, EstadoIntento.EN_CURSO, null),
                        fila(pendiente, 1, EstadoIntento.EN_CURSO, null), fila(ajena, 1, EstadoIntento.EN_CURSO, null)))
                .consultar();
        assertThat(consultadas).singleElement().satisfies(c -> assertThat(c).containsExactly(convA));
        assertThat(r.intentos()).singleElement().satisfies(i -> {
            assertThat(i.idConvocatoria()).isEqualTo(convA);
            assertThat(i.fase()).isEmpty();
        });
    }

    @Test
    void sinIntentosDevuelveListaVacia() {
        var r = servicio(yo(), m4(List.of(contexto(convA, sesionA, estudiante, "Autorizado", Optional.empty()))),
                List.of()).consultar();
        assertThat(r.intentos()).isEmpty();
        assertThat(r.ahoraServidor()).isEqualTo(T);
    }

    @Test
    void sinIdentidadEstudiantilNoConsultaNada() {
        assertThatThrownBy(() -> servicio(Optional.empty(), m4(List.of()), List.of()).consultar())
                .isInstanceOf(EstudianteNoIdentificadoException.class);
        assertThat(consultadas).isEmpty();
        assertThat(transacciones).isZero();
    }

    @Test
    void sinElContratoDeM4FallaCerrado503() {
        assertThatThrownBy(() -> servicio(yo(), null, List.of()).consultar())
                .isInstanceOf(ConsultaProgramacionNoDisponibleException.class);
        assertThat(consultadas).isEmpty();
    }

    @Test
    void intentoVencidoEnExploracionSeInformaTalCualSinFinalizarlo() {
        var vencido = new Fila(convA, UUID.randomUUID(), 1, EstadoIntento.EN_CURSO, Optional.empty(),
                Optional.of(FaseAcademica.EXPLORACION), T.minusSeconds(3600), T.minusSeconds(1), Optional.empty());
        var r = servicio(yo(), m4(List.of(contexto(convA, sesionA, estudiante, "Autorizado", Optional.empty()))),
                List.of(vencido)).consultar();
        var dto = IntentosPropiosEstudianteControlador.IntentoPropio.class;
        assertThat(r.intentos()).singleElement().satisfies(i -> {
            assertThat(i.estado()).isEqualTo(EstadoIntento.EN_CURSO);
            assertThat(i.limiteTemporal()).isBefore(r.ahoraServidor());
            assertThat(i.fin()).isEmpty();
        });
        assertThat(dto.getRecordComponents()).extracting(c -> c.getName()).containsExactly("idConvocatoria", "idSesion",
                "idIntento", "numeroIntento", "estado", "motivoFinalizacion", "fase", "inicio", "limiteTemporal", "fin");
    }
}
