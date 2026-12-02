package com.prisaly.m5.application.servicio;

import com.prisaly.m5.application.DatoAplicacionInvalidoException;
import com.prisaly.m5.application.acceso.EstudianteNoIdentificadoException;
import com.prisaly.m5.application.acceso.IdentidadEstudianteActual;
import com.prisaly.m5.application.acceso.IdentificadorEstudiante;
import com.prisaly.m5.application.fase.FaseAcademica;
import com.prisaly.m5.application.port.ConsultaIntentosPropios;
import com.prisaly.m5.application.port.ConvocatoriasPropias;
import com.prisaly.m5.domain.intento.EstadoIntento;
import com.prisaly.m5.domain.intento.MotivoFinalizacion;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * DC-CIERRE-F1-01 C2a: intentos propios para recuperarlos desde cualquier sesión o navegador.
 *
 * <ul>
 *   <li>Identidad solo de M1 (vía {@link IdentidadEstudianteActual}); no recibe identificadores del cliente.</li>
 *   <li>Convocatorias propias autorizadas y no retiradas de M4; después, lectura sin bloqueo de M5.</li>
 *   <li>Devuelve <b>todos</b> los intentos. No decide cuál es el académicamente válido, no finaliza intentos vencidos,
 *       no crea participaciones ni consume autorizaciones, y no evalúa RF-22, DD-01, DD-04, elegibilidad ni
 *       calificación.</li>
 * </ul>
 */
public final class ConsultarIntentosPropiosServicio {

    public record IntentoPropio(UUID idConvocatoria, UUID idSesion, UUID idIntento, int numeroIntento,
            EstadoIntento estado, Optional<MotivoFinalizacion> motivoFinalizacion, Optional<FaseAcademica> fase,
            Instant inicio, Instant limiteTemporal, Optional<Instant> fin) {
    }

    public record IntentosPropios(Instant ahoraServidor, List<IntentoPropio> intentos) {
        public IntentosPropios {
            intentos = List.copyOf(intentos);
        }
    }

    private final IdentidadEstudianteActual identidad;
    private final ConvocatoriasPropias convocatorias;
    private final ConsultaIntentosPropios lectura;
    private final Function<Supplier<IntentosPropios>, IntentosPropios> transaccionLectura;

    /**
     * @param transaccionLectura frontera de solo lectura que aporta el ensamblaje (la aplicación sigue libre de Spring)
     */
    public ConsultarIntentosPropiosServicio(IdentidadEstudianteActual identidad, ConvocatoriasPropias convocatorias,
            ConsultaIntentosPropios lectura, Function<Supplier<IntentosPropios>, IntentosPropios> transaccionLectura) {
        if (identidad == null || convocatorias == null || lectura == null || transaccionLectura == null) {
            throw new DatoAplicacionInvalidoException("La consulta de intentos propios requiere sus colaboradores");
        }
        this.identidad = identidad;
        this.convocatorias = convocatorias;
        this.lectura = lectura;
        this.transaccionLectura = transaccionLectura;
    }

    public IntentosPropios consultar() {
        IdentificadorEstudiante estudiante = identidad.actual().orElseThrow(EstudianteNoIdentificadoException::new);
        return transaccionLectura.apply(() -> {
            Map<UUID, UUID> sesionPorConvocatoria = new LinkedHashMap<>();
            for (ConvocatoriasPropias.Convocatoria c : convocatorias.de(estudiante)) {
                sesionPorConvocatoria.put(c.idConvocatoria(), c.idSesion());
            }
            ConsultaIntentosPropios.Lectura leida = lectura.deConvocatorias(sesionPorConvocatoria.keySet());
            List<IntentoPropio> intentos = leida.filas().stream()
                    .filter(f -> sesionPorConvocatoria.containsKey(f.idConvocatoria()))
                    .map(f -> new IntentoPropio(f.idConvocatoria(), sesionPorConvocatoria.get(f.idConvocatoria()),
                            f.idIntento(), f.numeroIntento(), f.estado(), f.motivoFinalizacion(), f.fase(), f.inicio(),
                            f.limiteTemporal(), f.fin()))
                    .toList();
            return new IntentosPropios(leida.ahora(), intentos);
        });
    }
}
