package com.prisaly.m4.presentation.dto;

import com.prisaly.m4.application.port.DatosEstudiantesConvocadosPort.DatosEstudiante;
import com.prisaly.m4.domain.model.Convocatoria;

import java.time.Instant;
import java.util.UUID;

/**
 * Convocatoria vista por el docente titular de la sesión. DC-CIERRE-DOCENTE-02 añade {@code estudianteNombre} y
 * {@code estudianteCorreo} (campos aditivos, {@code null} si no se conocen) para reconocer al convocado sin UUID.
 */
public record ConvocatoriaResponse(
        UUID id,
        UUID sesionId,
        UUID estudianteId,
        Instant convocadoEn,
        String estadoAutorizacion,
        Instant fechaRetiro,
        String estudianteNombre,
        String estudianteCorreo) {
    public static ConvocatoriaResponse from(Convocatoria c) {
        return from(c, null);
    }

    public static ConvocatoriaResponse from(Convocatoria c, DatosEstudiante estudiante) {
        return new ConvocatoriaResponse(
                c.getId(),
                c.getSesionId(),
                c.getEstudianteId(),
                c.getConvocadoEn(),
                c.getEstadoAutorizacion(),
                c.getFechaRetiro(),
                estudiante == null ? null : estudiante.nombre(),
                estudiante == null ? null : estudiante.correo());
    }
}
