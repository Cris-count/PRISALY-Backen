package com.prisaly.m5.application;

/** DC-CIERRE-F1-01 C1: el caso del intento no existe o no tiene un título publicable (404 sin detalles). */
public final class ExpedienteNoDisponibleException extends ParticipacionAplicacionException {
    public ExpedienteNoDisponibleException() {
        super("El expediente del intento no está disponible");
    }
}
