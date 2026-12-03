package com.prisaly.m5.application;

import com.prisaly.m5.application.fase.FaseAcademica;
import com.prisaly.m5.domain.intento.EstadoIntento;
import com.prisaly.m5.domain.intento.MotivoFinalizacion;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * DC-CIERRE-F1-01 C2a: intentos propios del estudiante autenticado, con el reloj del servidor. Incluye <b>todos</b> los
 * intentos (1 y 2) de cada convocatoria autorizada y no retirada; no indica cuál es el académicamente válido ni incluye
 * respuestas, calificación, elegibilidad o repeticiones disponibles.
 */
public record IntentosPropios(Instant ahoraServidor, List<IntentoPropio> intentos) {

    public IntentosPropios {
        Objects.requireNonNull(ahoraServidor, "ahoraServidor");
        intentos = List.copyOf(intentos);
    }

    /** @param fase vacío si el servidor no publica fases */
    public record IntentoPropio(UUID idConvocatoria, UUID idSesion, UUID idIntento, int numeroIntento,
            EstadoIntento estado, Optional<MotivoFinalizacion> motivoFinalizacion, Optional<FaseAcademica> fase,
            Instant inicio, Instant limiteTemporal, Optional<Instant> fin) {
    }
}
