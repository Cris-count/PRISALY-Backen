package com.prisaly.m5.application.acceso;

import com.prisaly.m4.api.ConsultaProgramacionNoDisponibleException;
import com.prisaly.m5.application.ExpedienteNoDisponibleException;
import com.prisaly.m5.application.IntentosPropios;
import com.prisaly.m5.application.ReferenciaIntento;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * DC-CIERRE-F1-01: consultas C2a y C1 por defecto del proxy cuando el ensamblaje no las aporta; fallan cerradas (503 y
 * 404). Viven fuera de {@link AccesoProtegidoParticipacion} para que el proxy no declare ningún método, ni siquiera
 * sintético, que reciba la identidad del estudiante.
 */
final class ConsultasF1NoDisponibles {

    static final Function<IdentificadorEstudiante, IntentosPropios> INTENTOS_PROPIOS = estudiante -> {
        throw new ConsultaProgramacionNoDisponibleException();
    };

    static final BiFunction<ReferenciaIntento, IdentificadorEstudiante, String> TITULO_EXPEDIENTE =
            (intento, estudiante) -> {
                throw new ExpedienteNoDisponibleException();
            };

    private ConsultasF1NoDisponibles() {
    }
}
