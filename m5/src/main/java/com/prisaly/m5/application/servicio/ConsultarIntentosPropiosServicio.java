package com.prisaly.m5.application.servicio;

import com.prisaly.m5.application.DatoAplicacionInvalidoException;
import com.prisaly.m5.application.IntentosPropios;
import com.prisaly.m5.application.acceso.IdentificadorEstudiante;
import com.prisaly.m5.application.port.ConsultaIntentosPropios;
import com.prisaly.m5.application.port.ConvocatoriasPropias;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * DC-CIERRE-F1-01 C2a: intentos propios para recuperarlos desde cualquier sesión o navegador. Lo invoca solo el proxy
 * {@link com.prisaly.m5.application.acceso.AccesoProtegidoParticipacion}, que antes resuelve la identidad con M1.
 *
 * <ul>
 *   <li>Convocatorias propias autorizadas y no retiradas de M4; después, lectura sin bloqueo de M5.</li>
 *   <li>Devuelve <b>todos</b> los intentos. No decide cuál es el académicamente válido, no finaliza intentos vencidos,
 *       no crea participaciones ni consume autorizaciones, y no evalúa RF-22, DD-01, DD-04, elegibilidad ni
 *       calificación.</li>
 * </ul>
 */
public final class ConsultarIntentosPropiosServicio {

    private final ConvocatoriasPropias convocatorias;
    private final ConsultaIntentosPropios lectura;
    private final Function<Supplier<IntentosPropios>, IntentosPropios> transaccionLectura;

    /** @param transaccionLectura frontera de solo lectura que aporta el ensamblaje (la aplicación sigue libre de Spring) */
    public ConsultarIntentosPropiosServicio(ConvocatoriasPropias convocatorias, ConsultaIntentosPropios lectura,
            Function<Supplier<IntentosPropios>, IntentosPropios> transaccionLectura) {
        if (convocatorias == null || lectura == null || transaccionLectura == null) {
            throw new DatoAplicacionInvalidoException("La consulta de intentos propios requiere sus colaboradores");
        }
        this.convocatorias = convocatorias;
        this.lectura = lectura;
        this.transaccionLectura = transaccionLectura;
    }

    public IntentosPropios consultar(IdentificadorEstudiante estudiante) {
        if (estudiante == null) {
            throw new DatoAplicacionInvalidoException("El estudiante es obligatorio");
        }
        return transaccionLectura.apply(() -> {
            Map<UUID, UUID> sesionPorConvocatoria = new LinkedHashMap<>();
            for (ConvocatoriasPropias.Convocatoria c : convocatorias.de(estudiante)) {
                sesionPorConvocatoria.put(c.idConvocatoria(), c.idSesion());
            }
            ConsultaIntentosPropios.Lectura leida = lectura.deConvocatorias(sesionPorConvocatoria.keySet());
            List<IntentosPropios.IntentoPropio> intentos = leida.filas().stream()
                    .filter(f -> sesionPorConvocatoria.containsKey(f.idConvocatoria()))
                    .map(f -> new IntentosPropios.IntentoPropio(f.idConvocatoria(),
                            sesionPorConvocatoria.get(f.idConvocatoria()), f.idIntento(), f.numeroIntento(), f.estado(),
                            f.motivoFinalizacion(), f.fase(), f.inicio(), f.limiteTemporal(), f.fin()))
                    .toList();
            return new IntentosPropios(leida.ahora(), intentos);
        });
    }
}
