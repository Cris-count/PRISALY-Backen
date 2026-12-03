package com.prisaly.m3.application.port;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * DC-CIERRE-EVALUACION-FINAL-02: excepción controlada a F303 para completar, una sola vez y solo por el docente
 * propietario, los valores de rúbrica que faltan en un caso publicado antes de que M3 los exigiera (M6 no puede
 * calificarlo). Nunca modifica valores existentes, preguntas, opciones, intentos ni respuestas.
 */
public interface RecuperacionValoresPort {

    String NO_PUBLICADO = "RECOVERY_NOT_PUBLISHED";
    String SIN_RUBRICA = "RECOVERY_NO_RUBRIC";
    String YA_REALIZADA = "RECOVERY_ALREADY_DONE";
    String SIN_FALTANTES = "RECOVERY_NO_MISSING_VALUES";
    String CON_CALIFICACIONES = "RECOVERY_GRADES_EXIST";
    String VALORES_DISTINTOS = "RECOVERY_VALUES_MISMATCH";
    String RECHAZADA = "RECOVERY_REJECTED";

    Estado consultar(String userId, UUID caso);

    Resultado completar(String userId, UUID caso, String motivo, Map<UUID, BigDecimal> valores);

    /** Sin respuestas de estudiantes: solo el contenido y los conteos que deciden la elegibilidad. */
    record Estado(UUID idCaso, String titulo, boolean elegible, String motivoNoElegible,
            List<PreguntaSinValor> preguntasSinValor, int valoresRegistrados, BigDecimal totalRegistrado,
            int sesiones, int participaciones, int intentosFinalizados, long calificaciones, Previa recuperacionPrevia) { }

    record PreguntaSinValor(UUID idPregunta, String enunciado, String escenario, int ordenEscenario, int orden) { }

    record Previa(Instant fecha, String motivo) { }

    record Resultado(UUID idRecuperacion, Instant fecha, Map<UUID, BigDecimal> valores, BigDecimal totalPuntos) { }
}
