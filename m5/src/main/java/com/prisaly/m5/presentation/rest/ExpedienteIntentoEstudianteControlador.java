package com.prisaly.m5.presentation.rest;

import com.prisaly.m5.application.ExpedienteIntento;
import com.prisaly.m5.application.ReferenciaIntento;
import com.prisaly.m5.application.acceso.AccesoProtegidoParticipacion;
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
 * Identidad y titularidad las verifica el proxy {@link AccesoProtegidoParticipacion}, como en {@code /contenido}.
 */
@RestController
@RequestMapping("/v1/estudiantes/intentos")
public class ExpedienteIntentoEstudianteControlador {

    public record ExpedienteInicialResponse(UUID idIntento, String titulo) {
    }

    private final AccesoProtegidoParticipacion acceso;

    public ExpedienteIntentoEstudianteControlador(AccesoProtegidoParticipacion acceso) {
        this.acceso = acceso;
    }

    @GetMapping("/{idIntento}/expediente")
    public ResponseEntity<ExpedienteInicialResponse> consultar(@PathVariable("idIntento") UUID idIntento) {
        ExpedienteIntento expediente = acceso.consultarExpediente(new ReferenciaIntento(idIntento.toString()));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new ExpedienteInicialResponse(expediente.idIntento(), expediente.titulo()));
    }
}
