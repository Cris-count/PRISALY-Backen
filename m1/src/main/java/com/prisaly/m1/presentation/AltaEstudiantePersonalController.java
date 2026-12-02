package com.prisaly.m1.presentation;

import com.prisaly.m1.application.port.EstudianteRegistroPort.EstudianteRegistrado;
import com.prisaly.m1.application.service.AltaEstudianteService;
import jakarta.validation.Valid;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnProperty(name = "prisaly.m1.alta-estudiantes.enabled", havingValue = "true")
public class AltaEstudiantePersonalController {
    private final AltaEstudianteService servicio;

    public AltaEstudiantePersonalController(AltaEstudianteService servicio) {
        this.servicio = servicio;
    }

    @PostMapping("/v1/personal/estudiantes")
    public ResponseEntity<EstudianteRegistrado> crear(
            @Valid @RequestBody AdministracionEstudiantesController.EstudianteAltaRequest alta) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(servicio.altaPorPersonal(alta.nombre().trim(), alta.correo()));
    }
}
