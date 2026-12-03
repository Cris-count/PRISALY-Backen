package com.prisaly.m1.presentation;

import com.prisaly.m1.application.service.PerfilEstudianteService;
import com.prisaly.m1.presentation.dto.ErrorResponse;
import com.prisaly.m1.presentation.dto.PerfilEstudianteResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * DC-CIERRE-F1-01 C3: {@code GET /v1/estudiantes/me}. Name and email of the authenticated student account (DD-02 B
 * session cookie), never of the address typed in the access form. No parameters: another account cannot be requested.
 * While DD-02 is disabled the route answers 501 {@code ESTUDIANTE_ACCESS_PENDING_CONTRACT}, as the access routes do.
 */
@RestController
public class PerfilEstudianteController {

    private final ObjectProvider<PerfilEstudianteService> perfiles;
    private final boolean habilitado;

    public PerfilEstudianteController(ObjectProvider<PerfilEstudianteService> perfiles,
            @Value("${prisaly.m1.student-access.enabled:false}") boolean habilitado) {
        this.perfiles = perfiles;
        this.habilitado = habilitado;
    }

    @GetMapping("/v1/estudiantes/me")
    public ResponseEntity<?> perfil() {
        PerfilEstudianteService servicio = habilitado ? perfiles.getIfAvailable() : null;
        if (servicio == null) {
            return ResponseEntity.status(HttpStatus.NOT_IMPLEMENTED).cacheControl(CacheControl.noStore())
                    .body(new ErrorResponse(EstudianteCuentaController.CODE_ESTUDIANTE_ACCESS_PENDING,
                            "Student access must be coordinated with M4/M5; DD-02 is not activated"));
        }
        PerfilEstudianteService.Perfil perfil = servicio.perfilActual();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new PerfilEstudianteResponse(perfil.nombre(), perfil.correo()));
    }
}
