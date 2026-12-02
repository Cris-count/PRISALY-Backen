package com.prisaly.m3.api;

import java.util.Optional;
import java.util.UUID;

/**
 * DC-CIERRE-F1-01 C1: proyección pública mínima del caso para el expediente inicial del estudiante. Solo el título de un
 * caso publicado y activo; nunca historia, desarrollo situacional, escenarios, preguntas, opciones, soluciones ni
 * rúbrica. El llamador acredita la titularidad y resuelve el caso desde una programación de M4 (no desde el cliente).
 * Requiere una transacción de lectura existente.
 */
public interface TituloCasoEstudiantilPort {

    /** Título del caso publicado y activo; vacío si no existe, no está publicado o activo, o no tiene título. */
    Optional<String> tituloPublicado(UUID idCaso);
}
