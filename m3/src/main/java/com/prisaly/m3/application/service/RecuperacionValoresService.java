package com.prisaly.m3.application.service;

import com.prisaly.m3.application.port.CaseAuthorizationPort;
import com.prisaly.m3.application.port.CasoCurrentUserPort;
import com.prisaly.m3.application.port.RecuperacionValoresPort;
import com.prisaly.m3.domain.rule.CasoDomainException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * DC-CIERRE-EVALUACION-FINAL-02: «Completar valores de evaluación». Exige identidad, MODIFICAR_CASO y CONSULTAR_CASO
 * (como cualquier edición de caso) y propiedad del caso (comprobada por el adaptador sobre la fila bloqueada). La
 * operación queda en la tabla RecuperacionValoresRubrica y en AUDITORIA_CASO con responsable, fecha, motivo y valores.
 */
public final class RecuperacionValoresService {
    private static final Logger auditoria = LoggerFactory.getLogger(CasoTransicionService.LOGGER_AUDITORIA);

    private final CasoCurrentUserPort identity;
    private final CaseAuthorizationPort authorization;
    private final RecuperacionValoresPort port;

    public RecuperacionValoresService(CasoCurrentUserPort identity, CaseAuthorizationPort authorization,
            RecuperacionValoresPort port) {
        this.identity = identity;
        this.authorization = authorization;
        this.port = port;
    }

    public RecuperacionValoresPort.Estado consultar(UUID caso) {
        Objects.requireNonNull(caso, "caso");
        UUID user = autorizado(caso);
        return port.consultar(user.toString(), caso);
    }

    public RecuperacionValoresPort.Resultado completar(UUID caso, String motivo, boolean confirmado,
            Map<UUID, BigDecimal> valores) {
        Objects.requireNonNull(caso, "caso");
        UUID user = autorizado(caso);
        if (!confirmado) {
            throw new IllegalArgumentException("explicit teacher confirmation is required");
        }
        try {
            var resultado = port.completar(user.toString(), caso, motivo, valores);
            auditoria.info("AUDITORIA_CASO accion=COMPLETAR_VALORES caso={} usuario={} fecha={} resultado=EXITOSO"
                    + " recuperacion={} valores={} total={} motivo=\"{}\"", caso, user, resultado.fecha(),
                    resultado.idRecuperacion(), new TreeMap<>(resultado.valores()), resultado.totalPuntos(), linea(motivo));
            return resultado;
        } catch (CasoDomainException rechazo) {
            auditar(caso, user, "RECHAZADO:" + rechazo.code());
            throw rechazo;
        } catch (IllegalArgumentException invalido) {
            auditar(caso, user, "RECHAZADO:INVALID_CASE_REQUEST");
            throw invalido;
        } catch (RuntimeException fallo) {
            auditar(caso, user, "FALLO");
            throw fallo;
        }
    }

    private UUID autorizado(UUID caso) {
        UUID user = VerificacionCaso.usuarioActual(identity);
        try {
            VerificacionCaso.exigir(() -> authorization != null
                    && authorization.canModifyCase(user.toString(), caso.toString()), "Recovery is not authorized");
            if (port == null) { throw VerificacionCaso.noDisponible(); }
        } catch (CasoDomainException rechazo) {
            auditar(caso, user, "RECHAZADO:" + rechazo.code());
            throw rechazo;
        }
        return user;
    }

    private static void auditar(UUID caso, UUID usuario, String resultado) {
        auditoria.info("AUDITORIA_CASO accion=COMPLETAR_VALORES caso={} usuario={} fecha={} resultado={}",
                caso, usuario, Instant.now(), resultado);
    }

    /** Una sola línea en el registro: el motivo completo queda en la base. */
    private static String linea(String motivo) {
        String t = motivo == null ? "" : motivo.strip().replaceAll("[\\r\\n\\t\"]+", " ");
        return t.length() > 300 ? t.substring(0, 300) + "…" : t;
    }
}
