package com.prisaly.m5.presentation.rest;

import com.prisaly.m5.application.ReferenciaIntento;
import com.prisaly.m5.application.servicio.ConsultarExpedienteServicio;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * DC-CIERRE-F1-01 C1: {@code GET /v1/estudiantes/intentos/{idIntento}/expediente}. Exactamente {@code idIntento} y
 * {@code titulo}; nada de historia, desarrollo situacional, instrucciones, preguntas, soluciones, rúbrica ni narrativa.
 */
@RestController
@RequestMapping("/v1/estudiantes/intentos")
public class ExpedienteIntentoEstudianteControlador {

    public record ExpedienteInicialResponse(UUID idIntento, String titulo) {
    }

    private final ConsultarExpedienteServicio expedientes;

    public ExpedienteIntentoEstudianteControlador(ConsultarExpedienteServicio expedientes) {
        this.expedientes = expedientes;
    }

    @GetMapping("/{idIntento}/expediente")
    public ResponseEntity<ExpedienteInicialResponse> consultar(@PathVariable("idIntento") UUID idIntento) {
        var expediente = expedientes.consultar(new ReferenciaIntento(idIntento.toString()));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new ExpedienteInicialResponse(expediente.idIntento(), expediente.titulo()));
    }
}
