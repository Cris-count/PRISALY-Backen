package com.prisaly.m1.presentation;

import com.prisaly.m1.api.IdentityDomainException;
import com.prisaly.m1.application.service.AdministracionIdentidadService;
import com.prisaly.m1.application.service.GestionActivacionDocenteService;
import com.prisaly.m1.domain.model.AsignacionPermiso;
import com.prisaly.m1.domain.model.Permiso;
import com.prisaly.m1.domain.model.Usuario;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * DM1-04 (DC-M1-04): administrative API authorized by Dirección Central, following ARQ-008.3 paths under /v1.
 * Role assignment (PUT /admin/usuarios/{id}/roles/{idRol}) is NOT implemented: incompatible with BD-005.2's single role.
 * Revocation (DELETE) is not in ARQ-008.3; it was authorized by DC-M1-04.
 */
@RestController
@RequestMapping("/v1/admin")
public class AdministracionController {
    private static final Logger auditoria = LoggerFactory.getLogger(AdministracionIdentidadService.LOGGER_AUDITORIA);
    private final AdministracionIdentidadService servicio;
    private final GestionActivacionDocenteService activacion;

    /**
     * @param activacion D-05 (DC-77, candidate): present only with {@code prisaly.m1.activacion-docente.enabled=true};
     *                   then every new teacher receives the activation invitation right after the account commits
     */
    public AdministracionController(AdministracionIdentidadService servicio,
            ObjectProvider<GestionActivacionDocenteService> activacion) {
        this.servicio = servicio;
        this.activacion = activacion.getIfAvailable();
    }

    /** La contraseña inicial opcional se admite en la instancia de práctica. */
    public record DocenteAltaRequest(@NotBlank @Size(max = 150) String nombre,
            @NotBlank @Email @Size(max = 255) String correo, String password) { }

    public record UsuarioDocente(UUID idUsuario, String nombre, String correo, String estado) { }

    public record RolResumen(Integer idRol, String nombre) { }

    /** ARQ-008.3 PermisoResumen plus {@code codigo} (conciliation item C-ADM-02: the code is the operational key). */
    public record PermisoResumen(Integer idPermiso, String codigo, String nombre) {
        static PermisoResumen de(Permiso p) {
            return new PermisoResumen(p.getIdPermiso(), p.getCodigo(), p.getNombre());
        }
    }

    public record Listado<T>(List<T> items) { }

    public record AsignacionPermisoUsuario(UUID idUsuario, Integer idPermiso, boolean habilitado) { }

    @PostMapping("/docentes")
    public ResponseEntity<UsuarioDocente> altaDocente(@Valid @RequestBody DocenteAltaRequest request) {
        Usuario creado = servicio.altaDocente(request.nombre().trim(), request.correo(), request.password());
        if (activacion != null && request.password() == null) {
            // The account is already committed: an invitation failure keeps the 201 (contract unchanged) and is
            // audited; the administrator re-issues it with POST /v1/admin/docentes/{id}/activacion.
            try {
                activacion.emitir(creado.getIdUsuario());
            } catch (RuntimeException fallo) {
                String codigo = fallo instanceof IdentityDomainException d ? d.code() : fallo.getClass().getSimpleName();
                auditoria.warn("AUDITORIA_IDENTIDAD accion=INVITACION_ACTIVACION usuario={} resultado=FALLIDA codigo={}",
                        creado.getIdUsuario(), codigo);
            }
        }
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new UsuarioDocente(creado.getIdUsuario(), creado.getNombre(), creado.getCorreo(), creado.getEstado()));
    }

    @GetMapping("/roles")
    public Listado<RolResumen> roles() {
        return new Listado<>(servicio.roles().stream().map(r -> new RolResumen(r.getIdRol(), r.getNombre())).toList());
    }

    @GetMapping("/permisos")
    public Listado<PermisoResumen> permisos() {
        return new Listado<>(servicio.permisos().stream().map(PermisoResumen::de).toList());
    }

    @GetMapping("/usuarios/{idUsuario}/permisos")
    public Listado<PermisoResumen> permisosDeUsuario(@PathVariable UUID idUsuario) {
        return new Listado<>(servicio.permisosDeUsuario(idUsuario).stream().map(PermisoResumen::de).toList());
    }

    public record PermisosSolicitud(@NotEmpty List<@NotNull @Positive Integer> idsPermisos) { }

    @PostMapping("/usuarios/{idUsuario}/permisos")
    public Listado<AsignacionPermisoUsuario> asignarVarios(@PathVariable UUID idUsuario,
            @Valid @RequestBody PermisosSolicitud solicitud) {
        return new Listado<>(servicio.asignarVarios(idUsuario, solicitud.idsPermisos()).stream()
                .map(a -> new AsignacionPermisoUsuario(a.getIdUsuario(), a.getIdPermiso(), a.isHabilitado())).toList());
    }

    @PutMapping("/usuarios/{idUsuario}/permisos/{idPermiso}")
    public AsignacionPermisoUsuario asignar(@PathVariable UUID idUsuario, @PathVariable Integer idPermiso) {
        AsignacionPermiso a = servicio.asignar(idUsuario, idPermiso);
        return new AsignacionPermisoUsuario(a.getIdUsuario(), a.getIdPermiso(), a.isHabilitado());
    }

    @DeleteMapping("/usuarios/{idUsuario}/permisos/{idPermiso}")
    public ResponseEntity<Void> revocar(@PathVariable UUID idUsuario, @PathVariable Integer idPermiso) {
        servicio.revocar(idUsuario, idPermiso);
        return ResponseEntity.noContent().build();
    }
}
