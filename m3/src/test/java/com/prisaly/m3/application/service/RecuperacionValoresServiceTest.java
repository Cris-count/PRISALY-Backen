package com.prisaly.m3.application.service;

import static org.junit.jupiter.api.Assertions.*;

import com.prisaly.m3.application.port.CaseAuthorizationPort;
import com.prisaly.m3.application.port.RecuperacionValoresPort;
import com.prisaly.m3.domain.rule.CasoDomainException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** DC-CIERRE-EVALUACION-FINAL-02: the service authorizes and requires confirmation before reaching the port. */
class RecuperacionValoresServiceTest {
    static final UUID DOCENTE = UUID.randomUUID(), CASO = UUID.randomUUID(), PREGUNTA = UUID.randomUUID();

    final AtomicInteger llamadas = new AtomicInteger();
    final RecuperacionValoresPort port = new RecuperacionValoresPort() {
        @Override public Estado consultar(String userId, UUID caso) {
            llamadas.incrementAndGet();
            return new Estado(caso, "Caso", true, null, List.of(), 1, BigDecimal.ONE, 1, 1, 1, 0, null);
        }
        @Override public Resultado completar(String userId, UUID caso, String motivo, Map<UUID, BigDecimal> valores) {
            llamadas.incrementAndGet();
            assertEquals(DOCENTE.toString(), userId);
            return new Resultado(UUID.randomUUID(), Instant.now(), valores, new BigDecimal("10.00"));
        }
    };

    private static CaseAuthorizationPort autorizacion(boolean puedeModificar) {
        return new CaseAuthorizationPort() {
            @Override public boolean canCreateCase(String userId, String docenteId) { return false; }
            @Override public boolean canModifyCase(String userId, String caseId) { return puedeModificar; }
            @Override public boolean canPublishCase(String userId, String caseId) { return false; }
        };
    }

    private RecuperacionValoresService servicio(boolean puedeModificar) {
        return new RecuperacionValoresService(() -> DOCENTE, autorizacion(puedeModificar), port);
    }

    @Test void sinPermisoDeModificarNoLlegaAlPuerto() {
        var ex = assertThrows(CasoDomainException.class, () -> servicio(false).completar(CASO, "Motivo suficiente", true,
                Map.of(PREGUNTA, BigDecimal.TEN)));
        assertEquals("FORBIDDEN", ex.code());
        assertThrows(CasoDomainException.class, () -> servicio(false).consultar(CASO));
        assertEquals(0, llamadas.get());
    }

    @Test void sinIdentidadNoLlegaAlPuerto() {
        var s = new RecuperacionValoresService(() -> null, autorizacion(true), port);
        assertThrows(RuntimeException.class, () -> s.consultar(CASO));
        assertEquals(0, llamadas.get());
    }

    @Test void sinConfirmacionExplicitaSeRechaza() {
        assertThrows(IllegalArgumentException.class, () -> servicio(true).completar(CASO, "Motivo suficiente", false,
                Map.of(PREGUNTA, BigDecimal.TEN)));
        assertEquals(0, llamadas.get());
    }

    @Test void conPermisoYConfirmacionDelegaEnElPuerto() {
        var r = servicio(true).completar(CASO, "Motivo suficiente", true, Map.of(PREGUNTA, BigDecimal.TEN));
        assertEquals(new BigDecimal("10.00"), r.totalPuntos());
        assertTrue(servicio(true).consultar(CASO).elegible());
        assertEquals(2, llamadas.get());
    }
}
