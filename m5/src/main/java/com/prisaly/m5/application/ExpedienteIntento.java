package com.prisaly.m5.application;

import java.util.Objects;
import java.util.UUID;

/**
 * DC-CIERRE-F1-01 C1: expediente inicial del intento. Exclusivamente el identificador y el título del caso; nunca
 * historia, desarrollo situacional, instrucciones, preguntas, soluciones, rúbrica ni narrativa reservada.
 */
public record ExpedienteIntento(UUID idIntento, String titulo) {
    public ExpedienteIntento {
        Objects.requireNonNull(idIntento, "idIntento");
        Objects.requireNonNull(titulo, "titulo");
    }
}
