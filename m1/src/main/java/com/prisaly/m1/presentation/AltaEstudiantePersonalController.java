package com.prisaly.m1.presentation;

import com.prisaly.m1.application.port.EstudianteRegistroPort.EstudianteRegistrado;
import com.prisaly.m1.application.service.AltaEstudianteService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnProperty(name = "prisaly.m1.alta-estudiantes.enabled", havingValue = "true")
public class AltaEstudiantePersonalController {
    private final AltaEstudianteService servicio;

    public AltaEstudiantePersonalController(AltaEstudianteService servicio) {
        this.servicio = servicio;
    }

    /**
     * DC-CIERRE-DOCENTE-01: what a teacher sees of a student. Only what is needed to recognise and convoke them; no
     * internal user identifier, role, permissions or credential data.
     */
    public record EstudiantePersonal(UUID idEstudiante, String nombre, String correo, String estado) {
        static EstudiantePersonal de(EstudianteRegistrado e) {
            return new EstudiantePersonal(e.idEstudiante(), e.nombre(), e.correo(), e.estado());
        }
    }

    @PostMapping("/v1/personal/estudiantes")
    public ResponseEntity<EstudianteRegistrado> crear(
            @Valid @RequestBody AdministracionEstudiantesController.EstudianteAltaRequest alta) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(servicio.altaPorPersonal(alta.nombre().trim(), alta.correo()));
    }

    /**
     * DC-CIERRE-DOCENTE-01: {@code GET /v1/personal/estudiantes?q=} → 200 {@code {items:[{idEstudiante, nombre, correo,
     * estado}]}}, at most {@value AltaEstudianteService#LIMITE_BUSQUEDA_PERSONAL}, by name or email (case-insensitive
     * substring; empty lists the first ones). Active teacher or administrator only; {@code no-store}.
     */
    @GetMapping("/v1/personal/estudiantes")
    public ResponseEntity<AdministracionEstudiantesController.Listado<EstudiantePersonal>> buscar(
            @RequestParam(name = "q", required = false, defaultValue = "") String q) {
        List<EstudiantePersonal> items = servicio.buscarPorPersonal(q).stream().map(EstudiantePersonal::de).toList();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new AdministracionEstudiantesController.Listado<>(items));
    }
}
