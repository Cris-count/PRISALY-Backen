package com.prisaly.m5.presentation;

import com.prisaly.m5.application.fase.CuestionarioNoIniciadoException;
import com.prisaly.m5.application.fase.ExploracionCerradaException;
import com.prisaly.m5.application.fase.FasesNoDisponiblesException;
import com.prisaly.m5.application.fase.NarrativaNoDisponibleException;
import com.prisaly.m5.application.fase.SinFasesException;
import com.prisaly.m4.api.ConsultaProgramacionNoDisponibleException;
import com.prisaly.m5.application.ConvocatoriaNoEncontradaException;
import com.prisaly.m5.application.ContenidoIntentoNoDisponibleException;
import com.prisaly.m5.application.ExpedienteNoDisponibleException;
import com.prisaly.m5.application.DatoAplicacionInvalidoException;
import com.prisaly.m5.application.IntentoNoEncontradoException;
import com.prisaly.m5.application.LimiteTemporalVencidoException;
import com.prisaly.m5.application.RevisionObsoletaException;
import com.prisaly.m5.application.RepeticionNoHabilitadaException;
import com.prisaly.m5.application.acceso.AccesoIntentoDenegadoException;
import com.prisaly.m5.application.acceso.EstudianteNoIdentificadoException;
import com.prisaly.m5.application.inicio.InicioNoAutorizadoException;
import com.prisaly.m5.application.inicio.InicioNoDisponibleException;
import com.prisaly.m5.domain.intento.IntentoFinalizadoException;
import com.prisaly.m5.domain.intento.MotivoFinalizacionRequeridoException;
import com.prisaly.m5.domain.intento.RespuestaDuplicadaException;
import com.prisaly.m5.domain.intento.RespuestaNoRegistradaException;
import com.prisaly.m5.domain.intento.TransicionIntentoInvalidaException;
import com.prisaly.m5.domain.respuesta.DatoRespuestaInvalidoException;
import com.prisaly.m5.application.PersistenciaIntentoException;

import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.TransactionException;

import java.util.Optional;

/**
 * Traducción de las excepciones de M5 a estado HTTP, código y mensaje.
 *
 * <p>Independiente de Spring MVC para poder probarse sin servidor. Los códigos son una PROPUESTA:
 * ARQ-008.3 no está en el repositorio y deberá ratificarlos. Los errores internos y de la base
 * devuelven mensajes genéricos para no exponer detalles de persistencia.
 */
public final class TraductorErroresM5 {

    /** Error traducido: estado HTTP y cuerpo. */
    public record ErrorHttp(int estado, ErrorResponse cuerpo) {}

    static final String MENSAJE_CONFLICTO_DATOS = "La operación viola una restricción de los datos";
    static final String MENSAJE_INTERNO = "No fue posible completar la operación sobre el intento";

    private TraductorErroresM5() {}

    /** Traducción de una excepción conocida de M5; vacío si no corresponde a M5. */
    public static Optional<ErrorHttp> traducir(Throwable error) {
        if (error instanceof ContenidoIntentoNoDisponibleException e) {
            return error(409, "CONTENIDO_INTENTO_NO_DISPONIBLE", e.getMessage());
        }
        // DC-BE-SIM-B2B-B3-32 (Incremento B): fases académicas. Todas son 409 sin escritura; ninguna revela preguntas.
        if (error instanceof ExploracionCerradaException e) {
            return error(409, "EXPLORACION_CERRADA", e.getMessage()); // D-SIM-10 y R4
        }
        if (error instanceof CuestionarioNoIniciadoException e) {
            return error(409, "CUESTIONARIO_NO_INICIADO", e.getMessage()); // R2 y D-SIM-2
        }
        if (error instanceof SinFasesException e) {
            return error(409, "INTENTO_SIN_FASES", e.getMessage());
        }
        if (error instanceof NarrativaNoDisponibleException e) {
            return error(409, "NARRATIVA_NO_DISPONIBLE", e.getMessage());
        }
        if (error instanceof FasesNoDisponiblesException e) {
            return error(409, "FASES_NO_DISPONIBLES", e.getMessage());
        }
        if (error instanceof ConsultaProgramacionNoDisponibleException) {
            return error(
                    503,
                    ConsultaProgramacionNoDisponibleException.CODIGO,
                    "La consulta de programación no está disponible; inténtelo más tarde");
        }
        // PROVISIONAL y en disputa (decisión 7, m5/docs): según el contrato M1-M5
        // (docs/M1-M5-STUDENT-IDENTITY-CONTRACT.md), una petición autenticada sin
        // contexto de estudiante es 403; el 401 sin credenciales lo responde antes la
        // cadena de seguridad compartida. M4 responde 503 a la indisponibilidad (DD-02).
        if (error instanceof EstudianteNoIdentificadoException e) {
            return error(403, "STUDENT_IDENTITY_UNAVAILABLE", e.getMessage());
        }
        // PROVISIONAL: 403 o 404 para un intento ajeno sigue pendiente de decisión.
        if (error instanceof AccesoIntentoDenegadoException e) {
            return error(403, "FORBIDDEN", e.getMessage());
        }
        // PROVISIONAL (ARQ-008.3): inexistente y ajena no se distinguen.
        if (error instanceof ConvocatoriaNoEncontradaException e) {
            return error(404, "CONVOCATORIA_NO_ENCONTRADA", e.getMessage());
        }
        // PROVISIONAL (ARQ-008.3): una decisión académica pendiente impide iniciar.
        if (error instanceof InicioNoDisponibleException e) {
            return error(409, "INICIO_NO_DISPONIBLE", e.getMessage());
        }
        if (error instanceof InicioNoAutorizadoException e) {
            return error(403, "INICIO_NO_AUTORIZADO", e.getMessage());
        }
        if (error instanceof RepeticionNoHabilitadaException e) {
            return error(409, "REPETICION_NO_HABILITADA", e.getMessage());
        }
        // DC-CIERRE-F1-01 C1: el caso del intento no existe o no tiene título publicable.
        if (error instanceof ExpedienteNoDisponibleException e) {
            return error(404, "EXPEDIENTE_NO_DISPONIBLE", e.getMessage());
        }
        if (error instanceof IntentoNoEncontradoException e) {
            return error(404, "INTENTO_NO_ENCONTRADO", e.getMessage());
        }
        if (error instanceof DatoAplicacionInvalidoException
                || error instanceof DatoRespuestaInvalidoException
                || error instanceof MotivoFinalizacionRequeridoException) {
            return error(400, "DATOS_INVALIDOS", error.getMessage());
        }
        if (error instanceof LimiteTemporalVencidoException e) {
            return error(409, "LIMITE_TEMPORAL_VENCIDO", e.getMessage());
        }
        if (error instanceof RevisionObsoletaException e) {
            return error(409, "REVISION_OBSOLETA", e.getMessage());
        }
        if (error instanceof IntentoFinalizadoException e) {
            return error(409, "INTENTO_FINALIZADO", e.getMessage());
        }
        if (error instanceof TransicionIntentoInvalidaException e) {
            return error(409, "TRANSICION_INVALIDA", e.getMessage());
        }
        if (error instanceof RespuestaDuplicadaException e) {
            return error(409, "RESPUESTA_DUPLICADA", e.getMessage());
        }
        if (error instanceof RespuestaNoRegistradaException e) {
            return error(409, "RESPUESTA_NO_REGISTRADA", e.getMessage());
        }
        if (error instanceof DataIntegrityViolationException) {
            return error(409, "CONFLICTO_DATOS", MENSAJE_CONFLICTO_DATOS);
        }
        if (error instanceof PersistenciaIntentoException
                || error instanceof DataAccessException
                || error instanceof TransactionException) {
            return error(500, "ERROR_INTERNO", MENSAJE_INTERNO);
        }
        return Optional.empty();
    }

    private static Optional<ErrorHttp> error(int estado, String codigo, String mensaje) {
        return Optional.of(new ErrorHttp(estado, new ErrorResponse(codigo, mensaje)));
    }
}
