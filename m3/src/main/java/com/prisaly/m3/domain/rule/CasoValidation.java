package com.prisaly.m3.domain.rule;

import com.prisaly.m3.domain.model.Caso;
import com.prisaly.m3.domain.model.CasoEstado;
import com.prisaly.m3.domain.model.Escenario;
import com.prisaly.m3.domain.model.Pregunta;
import com.prisaly.m3.domain.model.Rubrica;
import com.prisaly.m3.domain.model.RubricaPregunta;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Pure validation rules that a case must pass before publication.
 */
public final class CasoValidation {

    public static final String CODE_CASE_INCOMPLETE = "CASE_INCOMPLETE";
    public static final String CODE_ARCHIVED_CASE_OPERATION_PENDING = "ARCHIVED_CASE_OPERATION_PENDING";
    public static final String CODE_INVALID_ESTIMATED_TIME = "INVALID_ESTIMATED_TIME";
    public static final String CODE_INVALID_QUESTION = "INVALID_QUESTION";
    public static final String CODE_INCONSISTENT_OPTIONS = "INCONSISTENT_OPTIONS";
    public static final String CODE_INCOMPLETE_RUBRIC = "INCOMPLETE_RUBRIC";
    public static final String CODE_QUESTION_WEIGHTS_INCOMPLETE = "QUESTION_WEIGHTS_INCOMPLETE";

    private CasoValidation() {
    }

    public static void assertValidEstimatedTime(int tiempoEstimadoSegundos) {
        if (tiempoEstimadoSegundos <= 0) {
            throw new CasoDomainException(
                    CODE_INVALID_ESTIMATED_TIME,
                    "Case estimated time in seconds must be greater than zero");
        }
    }

    public static void assertPublishable(Caso caso) {
        assertNotArchived(caso);
        if (caso.questionCount() == 0) {
            throw new CasoDomainException(
                    CODE_CASE_INCOMPLETE,
                    "A case without questions cannot be published");
        }
        for (Escenario escenario : caso.escenarios()) {
            for (Pregunta pregunta : escenario.preguntas()) {
                assertValidSingleChoiceQuestion(pregunta);
            }
        }
        assertRubricComplete(caso.rubrica());
        assertQuestionWeightsComplete(caso);
    }

    /**
     * DC-CIERRE-EVALUACION-FINAL-01: M6 ({@code EstrategiaPonderadaS1}) grades every question of the case with its
     * {@code RubricaPregunta.valorPregunta} and rejects the attempt with {@code PESOS_INCOMPLETOS} when one is missing.
     * Publication therefore requires that every question has an association whose value is greater than zero (the
     * positive NUMERIC(8,2) rule is already enforced by {@link RubricaPregunta}). M3 only checks presence; the grading
     * formula stays in M6.
     */
    public static void assertQuestionWeightsComplete(Caso caso) {
        Rubrica rubrica = caso.rubrica();
        // Every persisted rubric has an explicit structure (CasoPersistenceMapper). A legacy/transient rubric has no SQL
        // associations by definition and cannot be persisted, so the rule applies to the structural representation.
        if (rubrica == null || !rubrica.hasExplicitStructure()) {
            return;
        }
        Set<String> weighted = rubrica.preguntas().stream()
                .filter(p -> p.valorPregunta() != null && p.valorPregunta().signum() > 0)
                .map(p -> p.idPregunta().toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
        for (Escenario escenario : caso.escenarios()) {
            for (Pregunta pregunta : escenario.preguntas()) {
                if (!weighted.contains(pregunta.id().toLowerCase(Locale.ROOT))) {
                    throw new CasoDomainException(
                            CODE_QUESTION_WEIGHTS_INCOMPLETE,
                            "Question " + pregunta.id() + " has no rubric value; the case could not be graded");
                }
            }
        }
    }

    /** Structural safeguard until operations on archived cases are approved. */
    public static void assertNotArchived(Caso caso) {
        if (caso.estado() == CasoEstado.ARCHIVADO) {
            throw new CasoDomainException(CODE_ARCHIVED_CASE_OPERATION_PENDING,
                    "Operations on archived cases require an approved policy");
        }
    }

    public static void assertValidSingleChoiceQuestion(Pregunta pregunta) {
        if (pregunta.opciones().isEmpty()) {
            throw new CasoDomainException(
                    CODE_INVALID_QUESTION,
                    "Question " + pregunta.id() + " has no answer options");
        }
        long correctCount = pregunta.correctOptionCount();
        if (correctCount == 0) {
            throw new CasoDomainException(
                    CODE_INCONSISTENT_OPTIONS,
                    "Question " + pregunta.id() + " must have exactly one correct option");
        }
        if (correctCount > 1) {
            throw new CasoDomainException(
                    CODE_INCONSISTENT_OPTIONS,
                    "Question " + pregunta.id() + " must have exactly one correct option");
        }
    }

    public static void assertRubricComplete(Rubrica rubrica) {
        if (rubrica == null || !rubrica.isComplete()) {
            throw new CasoDomainException(
                    CODE_INCOMPLETE_RUBRIC,
                    "A case with an incomplete rubric cannot be validated or published");
        }
    }
}
