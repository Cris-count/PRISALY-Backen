package com.prisaly.m5.infrastructure.programacion;

import com.prisaly.m4.api.ConsultaProgramacionNoDisponibleException;
import com.prisaly.m4.api.ContextoProgramacion;
import com.prisaly.m4.api.ProgramacionAutenticadaPort;
import com.prisaly.m5.application.acceso.IdentificadorEstudiante;
import com.prisaly.m5.application.port.ConvocatoriasPropias;
import java.util.List;

/**
 * DC-CIERRE-F1-01 C2a: convocatorias propias sobre {@link ProgramacionAutenticadaPort#listarConvocatoriasPropias()}
 * (M4 resuelve al estudiante con M1). Mismo filtro que {@code GET /v1/estudiantes/convocatorias}: {@code Autorizado} y
 * sin {@code fechaRetiro}. Además descarta, cerrado, cualquier contexto de otro estudiante. Sin el contrato: 503.
 */
public final class ConvocatoriasPropiasDesdeM4 implements ConvocatoriasPropias {

    static final String AUTORIZADO = "Autorizado";

    private final ProgramacionAutenticadaPort programacion;

    public ConvocatoriasPropiasDesdeM4(ProgramacionAutenticadaPort programacion) {
        this.programacion = programacion;
    }

    @Override
    public List<Convocatoria> de(IdentificadorEstudiante estudiante) {
        if (programacion == null) {
            throw new ConsultaProgramacionNoDisponibleException();
        }
        return programacion.listarConvocatoriasPropias().stream()
                .filter(c -> c.estudianteId().toString().equals(estudiante.valor()))
                .filter(ConvocatoriasPropiasDesdeM4::autorizada)
                .map(c -> new Convocatoria(c.convocatoriaId(), c.sesionId()))
                .toList();
    }

    static boolean autorizada(ContextoProgramacion c) {
        return AUTORIZADO.equals(c.estadoAutorizacionConvocatoria()) && c.fechaRetiroConvocatoria().isEmpty();
    }
}
