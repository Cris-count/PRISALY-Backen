package com.prisaly.m5.application.port;

import com.prisaly.m5.application.acceso.IdentificadorEstudiante;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * DC-CIERRE-F1-01 C2a: convocatorias del estudiante autenticado, autorizadas y no retiradas, según M4. Es un filtro de
 * datos persistidos, no una regla de elegibilidad. Sin el contrato de M4 falla cerrado (503).
 */
@FunctionalInterface
public interface ConvocatoriasPropias {

    record Convocatoria(UUID idConvocatoria, UUID idSesion) {
        public Convocatoria {
            Objects.requireNonNull(idConvocatoria, "idConvocatoria");
            Objects.requireNonNull(idSesion, "idSesion");
        }
    }

    List<Convocatoria> de(IdentificadorEstudiante estudiante);
}
