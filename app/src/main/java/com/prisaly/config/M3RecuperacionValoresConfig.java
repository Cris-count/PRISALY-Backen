package com.prisaly.config;

import com.prisaly.m3.application.port.CaseAuthorizationPort;
import com.prisaly.m3.application.port.CasoCurrentUserPort;
import com.prisaly.m3.application.port.RecuperacionValoresPort;
import com.prisaly.m3.application.service.RecuperacionValoresService;
import com.prisaly.m3.infrastructure.persistence.jpa.RecuperacionValoresAdapter;
import com.prisaly.m4.infrastructure.config.M4SchemaContract;
import jakarta.persistence.EntityManagerFactory;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * DC-CIERRE-EVALUACION-FINAL-02: recuperación auditada de valores de rúbrica (excepción controlada a F303, V027).
 * Desactivada por defecto. Activa, exige un contrato de esquema que incluya V027; si no, el arranque falla cerrado.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "prisaly.m3.recuperacion-valores", name = "enabled", havingValue = "true")
public class M3RecuperacionValoresConfig {
    static final String CODIGO = "M3-RECUPERACION-VALORES-ESQUEMA";
    static final Set<String> PERMITIDOS = Set.of(M4SchemaContract.V013_INTEGRAL_DC92_SIM_F303R);

    @Bean
    RecuperacionValoresPort recuperacionValoresPort(EntityManagerFactory emf, PlatformTransactionManager manager,
            @Value("${prisaly.m4.schema-contract:" + M4SchemaContract.VIGENTE + "}") String contrato) {
        verificar(contrato);
        return new RecuperacionValoresAdapter(emf, manager);
    }

    @Bean
    RecuperacionValoresService recuperacionValoresService(ObjectProvider<CasoCurrentUserPort> identidad,
            ObjectProvider<CaseAuthorizationPort> autorizacion, RecuperacionValoresPort port) {
        return new RecuperacionValoresService(identidad.getIfAvailable(), autorizacion.getIfAvailable(), port);
    }

    static void verificar(String contrato) {
        if (!PERMITIDOS.contains(contrato)) {
            throw new IllegalStateException(CODIGO + ": la recuperación de valores requiere el contrato " + PERMITIDOS
                    + " (V027); contrato declarado: " + contrato);
        }
    }
}
