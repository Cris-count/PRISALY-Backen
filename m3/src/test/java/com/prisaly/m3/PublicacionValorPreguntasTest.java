package com.prisaly.m3;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.prisaly.m3.application.port.CaseAuthorizationPort;
import com.prisaly.m3.application.port.CasoRepositoryPort;
import com.prisaly.m3.application.service.CasoApplicationService;
import com.prisaly.m3.domain.builder.CasoBuilder;
import com.prisaly.m3.domain.model.Caso;
import com.prisaly.m3.domain.model.CasoEstado;
import com.prisaly.m3.domain.model.CriterioRubrica;
import com.prisaly.m3.domain.model.OpcionRespuesta;
import com.prisaly.m3.domain.model.Pregunta;
import com.prisaly.m3.domain.model.Rubrica;
import com.prisaly.m3.domain.model.RubricaPregunta;
import com.prisaly.m3.domain.rule.CasoDomainException;
import com.prisaly.m3.domain.rule.CasoPublication;
import com.prisaly.m3.domain.rule.CasoValidation;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;

/**
 * DC-CIERRE-EVALUACION-FINAL-01: M6 (EstrategiaPonderadaS1, PESOS_INCOMPLETOS) only grades when every question has a
 * {@code RubricaPregunta.valorPregunta} greater than zero, so M3 no longer publishes a case that could not be graded.
 */
class PublicacionValorPreguntasTest {

    private static final String CASE = "aaaaaaaa-0000-4000-8000-000000000001";
    private static final String RUBRIC = "bbbbbbbb-0000-4000-8000-000000000001";
    private static final String Q1 = "cccccccc-0000-4000-8000-000000000001";
    private static final String Q2 = "cccccccc-0000-4000-8000-000000000002";
    private static final String A1 = "dddddddd-0000-4000-8000-000000000001";
    private static final String A2 = "dddddddd-0000-4000-8000-000000000002";
    private static final List<CriterioRubrica> CRITERIOS = List.of(new CriterioRubrica("c1", "Razonamiento", 5));

    @Test
    void publicaCuandoTodasLasPreguntasTienenValor() {
        Caso publicado = CasoPublication.publish(caso(Set.of(valor(A1, Q1, "2.50"), valor(A2, Q2, "2.50"))));
        assertEquals(CasoEstado.PUBLICADO, publicado.estado());
    }

    @Test
    void rechazaLaPublicacionSiFaltaElValorDeUnaPregunta() {
        Caso borrador = caso(Set.of(valor(A1, Q1, "2.50")));
        CasoDomainException e = assertThrows(CasoDomainException.class, () -> CasoPublication.publish(borrador));
        assertEquals(CasoValidation.CODE_QUESTION_WEIGHTS_INCOMPLETE, e.code());
        assertTrue(e.getMessage().contains(Q2), "names the question without a value");
        assertEquals(CasoEstado.BORRADOR, borrador.estado());
    }

    @Test
    void rechazaLaPublicacionConCriteriosPeroSinNingunValor() {
        // The «PRUEBA» situation: criteria only, no question values.
        CasoDomainException e = assertThrows(CasoDomainException.class,
                () -> CasoValidation.assertPublishable(caso(Set.of())));
        assertEquals(CasoValidation.CODE_QUESTION_WEIGHTS_INCOMPLETE, e.code());
    }

    @Test
    void laReglaDeCriteriosSigueVigenteAntesQueLaDeValores() {
        Rubrica sinCriterios = new Rubrica(RUBRIC, List.of(), CASE, "Rúbrica", null, null, null, null,
                Set.of(valor(A1, Q1, "2.50"), valor(A2, Q2, "2.50")));
        CasoDomainException e = assertThrows(CasoDomainException.class,
                () -> CasoPublication.publish(builder(sinCriterios).buildDraft()));
        assertEquals(CasoValidation.CODE_INCOMPLETE_RUBRIC, e.code());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "0.001", "1000000.00"})
    void unValorInvalidoNoPuedeFormarParteDeLaRubrica(String invalido) {
        // Existing M3 rule (positive NUMERIC(8,2)); an invalid value never reaches publication.
        assertThrows(IllegalArgumentException.class, () -> valor(A1, Q1, invalido));
    }

    @Test
    void sinPermisoDePublicacionSeRechazaAntesDeValidarLosValores() {
        CasoApplicationService service = new CasoApplicationService(new CaseAuthorizationPort() {
            public boolean canCreateCase(String user, String owner) { return false; }
            public boolean canModifyCase(String user, String id) { return false; }
            public boolean canPublishCase(String user, String id) { return false; }
        }, Mockito.mock(CasoRepositoryPort.class));
        CasoDomainException sinValores = assertThrows(CasoDomainException.class,
                () -> service.publish("otro-docente", caso(Set.of())));
        assertEquals(CasoApplicationService.CODE_FORBIDDEN, sinValores.code());
        CasoDomainException completo = assertThrows(CasoDomainException.class,
                () -> service.publish("otro-docente", caso(Set.of(valor(A1, Q1, "1"), valor(A2, Q2, "1")))));
        assertEquals(CasoApplicationService.CODE_FORBIDDEN, completo.code());
    }

    @Test
    void conPermisoPublicaElCasoCompleto() {
        CasoApplicationService service = new CasoApplicationService(new CaseAuthorizationPort() {
            public boolean canCreateCase(String user, String owner) { return true; }
            public boolean canModifyCase(String user, String id) { return true; }
            public boolean canPublishCase(String user, String id) { return true; }
        }, Mockito.mock(CasoRepositoryPort.class));
        Caso publicado = service.publish("docente", caso(Set.of(valor(A1, Q1, "1"), valor(A2, Q2, "4"))));
        assertEquals(CasoEstado.PUBLICADO, publicado.estado());
    }

    private static Caso caso(Set<RubricaPregunta> valores) {
        return builder(new Rubrica(RUBRIC, CRITERIOS, CASE, "Rúbrica", null, new BigDecimal("5.00"), null, null,
                valores)).buildDraft();
    }

    private static CasoBuilder builder(Rubrica rubrica) {
        return new CasoBuilder().withId(CASE).withTitulo("Caso").withDocenteId("Docente")
                .withTiempoEstimadoSegundos(300).withRubrica(rubrica)
                .addEscenario("escenario", "Escenario").addPreguntaSeleccionUnica(pregunta(Q1))
                .addPreguntaSeleccionUnica(pregunta(Q2)).and();
    }

    private static Pregunta pregunta(String id) {
        return new Pregunta(id, "Pregunta " + id, List.of(new OpcionRespuesta("o-" + id, "Correcta", true),
                new OpcionRespuesta("x-" + id, "Incorrecta", false)));
    }

    private static RubricaPregunta valor(String id, String pregunta, String valor) {
        return new RubricaPregunta(id, RUBRIC, pregunta, new BigDecimal(valor), null);
    }
}
