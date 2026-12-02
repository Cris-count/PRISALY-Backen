package com.prisaly.m5.presentation.rest;

import com.prisaly.m5.application.IntentosPropios;
import com.prisaly.m5.application.acceso.AccesoProtegidoParticipacion;
import com.prisaly.m5.domain.intento.EstadoIntento;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * DC-CIERRE-F1-01 C2a: {@code GET /v1/estudiantes/intentos}. Intentos propios de las convocatorias autorizadas y no
 * retiradas del estudiante autenticado. Pasa por el proxy {@link AccesoProtegidoParticipacion} (identidad de M1). No
 * recibe parámetros; solo lectura; sin calificación ni elegibilidad (C2b).
 */
@RestController
@RequestMapping("/v1/estudiantes")
public class IntentosPropiosEstudianteControlador {

    public record IntentoPropio(UUID idConvocatoria, UUID idSesion, UUID idIntento, int numeroIntento, String estado,
            String motivoFinalizacion, String fase, Instant inicio, Instant limiteTemporal, Instant fin) {
        static IntentoPropio de(IntentosPropios.IntentoPropio i) {
            return new IntentoPropio(i.idConvocatoria(), i.idSesion(), i.idIntento(), i.numeroIntento(),
                    i.estado() == EstadoIntento.EN_CURSO ? "EnCurso" : "Finalizado",
                    i.motivoFinalizacion().map(Enum::name).orElse(null), i.fase().map(Enum::name).orElse(null),
                    i.inicio(), i.limiteTemporal(), i.fin().orElse(null));
        }
    }

    public record IntentosPropiosResponse(Instant ahoraServidor, List<IntentoPropio> intentos) {
    }

    private final AccesoProtegidoParticipacion acceso;

    public IntentosPropiosEstudianteControlador(AccesoProtegidoParticipacion acceso) {
        this.acceso = acceso;
    }

    @GetMapping("/intentos")
    public ResponseEntity<IntentosPropiosResponse> listar() {
        IntentosPropios propios = acceso.consultarIntentosPropios();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new IntentosPropiosResponse(
                propios.ahoraServidor(), propios.intentos().stream().map(IntentoPropio::de).toList()));
    }
}
