package com.prisaly.m1.application.service;

import com.prisaly.m1.api.IdentityDomainException;
import com.prisaly.m1.application.port.AuthenticatedStudent;
import com.prisaly.m1.application.port.StudentAccessPort;
import com.prisaly.m1.application.port.UsuarioRepositorioPort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * DC-CIERRE-F1-01 C3: name and email of the account bound to the current student session (DD-02 B). The identity comes
 * only from {@link StudentAccessPort}; nothing from the client selects the account. Read only.
 */
@Service
@ConditionalOnProperty(name = "prisaly.m1.student-access.enabled", havingValue = "true")
public class PerfilEstudianteService {

    public record Perfil(String nombre, String correo) {
    }

    private final StudentAccessPort acceso;
    private final UsuarioRepositorioPort usuarios;

    public PerfilEstudianteService(StudentAccessPort acceso, UsuarioRepositorioPort usuarios) {
        this.acceso = acceso;
        this.usuarios = usuarios;
    }

    @Transactional(readOnly = true)
    public Perfil perfilActual() {
        AuthenticatedStudent estudiante = acceso.requireCurrentStudent();
        return usuarios.buscarPorId(estudiante.userId())
                .map(u -> new Perfil(u.getNombre(), u.getCorreo()))
                .orElseThrow(() -> new IdentityDomainException(
                        DenyingStudentAccessService.CODE_STUDENT_IDENTITY_UNAVAILABLE, "Student identity unavailable"));
    }
}
