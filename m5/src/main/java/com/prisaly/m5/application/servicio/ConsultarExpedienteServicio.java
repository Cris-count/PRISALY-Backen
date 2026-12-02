package com.prisaly.m5.application.servicio;

import com.prisaly.m5.application.DatoAplicacionInvalidoException;
import com.prisaly.m5.application.ReferenciaIntento;
import com.prisaly.m5.application.acceso.ControlAccesoIntentos;
import com.prisaly.m5.application.acceso.IdentificadorEstudiante;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * DC-CIERRE-F1-01 C1: expediente inicial del intento (solo {@code idIntento} y título del caso).
 *
 * <p>Misma autorización que {@code /contenido}: identidad de M1 y titularidad del intento con
 * {@link ControlAccesoIntentos#verificar}, en la misma instantánea que la lectura. El caso se resuelve con el vínculo
 * M5 → M4 → M3, nunca con un identificador del cliente. No consulta ni cambia la fase: responde en exploración,
 * cuestionario, sin fases y con el intento finalizado; D-SIM-2 y D-SIM-10 siguen intactas en sus rutas.
 */
public final class ConsultarExpedienteServicio {

    public record Expediente(UUID idIntento, String titulo) {
    }

    private final ControlAccesoIntentos control;
    private final BiFunction<ReferenciaIntento, IdentificadorEstudiante, String> titulo;
    private final Function<Supplier<Expediente>, Expediente> transaccionLectura;

    /**
     * @param titulo título publicable del caso del intento; lanza
     *     {@link com.prisaly.m5.application.ExpedienteNoDisponibleException} si no lo hay
     */
    public ConsultarExpedienteServicio(ControlAccesoIntentos control,
            BiFunction<ReferenciaIntento, IdentificadorEstudiante, String> titulo,
            Function<Supplier<Expediente>, Expediente> transaccionLectura) {
        if (control == null || titulo == null || transaccionLectura == null) {
            throw new DatoAplicacionInvalidoException("La consulta del expediente requiere sus colaboradores");
        }
        this.control = control;
        this.titulo = titulo;
        this.transaccionLectura = transaccionLectura;
    }

    public Expediente consultar(ReferenciaIntento intento) {
        return transaccionLectura.apply(() -> {
            IdentificadorEstudiante estudiante = control.verificar(intento);
            return new Expediente(UUID.fromString(intento.valor()), titulo.apply(intento, estudiante));
        });
    }
}
