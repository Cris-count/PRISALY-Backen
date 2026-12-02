package com.prisaly.m5.application.port;

import com.prisaly.m5.application.fase.FaseAcademica;
import com.prisaly.m5.domain.intento.EstadoIntento;
import com.prisaly.m5.domain.intento.MotivoFinalizacion;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * DC-CIERRE-F1-01 C2a: lectura <b>sin bloqueo</b> de los intentos de unas convocatorias (tablas propias de M5). No
 * escribe, no bloquea filas y no evalúa elegibilidad, repetición ni calificación.
 */
public interface ConsultaIntentosPropios {

    /**
     * @param fase vacío si el servidor no publica fases ({@code prisaly.m5.exploracion.fases.enabled=false}); con fases,
     *     {@link FaseAcademica#SIN_FASES} para el intento sin fila {@code "FaseIntento"}
     */
    record Fila(UUID idConvocatoria, UUID idIntento, int numeroIntento, EstadoIntento estado,
            Optional<MotivoFinalizacion> motivoFinalizacion, Optional<FaseAcademica> fase, Instant inicio,
            Instant limiteTemporal, Optional<Instant> fin) {
        public Fila {
            Objects.requireNonNull(idConvocatoria, "idConvocatoria");
            Objects.requireNonNull(idIntento, "idIntento");
            Objects.requireNonNull(estado, "estado");
            Objects.requireNonNull(motivoFinalizacion, "motivoFinalizacion");
            Objects.requireNonNull(fase, "fase");
            Objects.requireNonNull(inicio, "inicio");
            Objects.requireNonNull(limiteTemporal, "limiteTemporal");
            Objects.requireNonNull(fin, "fin");
        }
    }

    /** {@code ahora} es el reloj de PostgreSQL ({@code clock_timestamp()}), el mismo que decide el vencimiento. */
    record Lectura(Instant ahora, List<Fila> filas) {
        public Lectura {
            Objects.requireNonNull(ahora, "ahora");
            filas = List.copyOf(filas);
        }
    }

    /** Todos los intentos de esas convocatorias, por convocatoria y número de intento; colección vacía → sin filas. */
    Lectura deConvocatorias(Collection<UUID> convocatorias);
}
