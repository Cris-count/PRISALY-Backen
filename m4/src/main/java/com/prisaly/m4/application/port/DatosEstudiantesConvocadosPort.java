package com.prisaly.m4.application.port;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * DC-CIERRE-DOCENTE-02: name and email of convoked students, so the session owner recognises them without
 * identifiers. Only called with the students of a listing already authorised by
 * {@code SesionAcademicaService.consultarConvocatoriasAutorizadas} (GESTIONAR_SESION + owner). Read only.
 */
public interface DatosEstudiantesConvocadosPort {
    record DatosEstudiante(String nombre, String correo) {}

    Map<UUID, DatosEstudiante> consultar(Collection<UUID> estudianteIds);
}
