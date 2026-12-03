package com.prisaly.m1.application.service;

import com.prisaly.m1.api.IdentityDomainException;
import com.prisaly.m1.application.port.EstudianteRegistroPort;
import com.prisaly.m1.application.port.EstudianteRegistroPort.EstudianteRegistrado;
import com.prisaly.m1.application.port.RolRepositorioPort;
import com.prisaly.m1.domain.model.Usuario;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * P-78 (DC-BE-D78-1-AUTORIZACION-CONTROLADA-79, candidate, QA only): administrative registration of students on the
 * official schema (no schema change). Created only by {@code AltaEstudiantesConfig} with
 * {@code prisaly.m1.alta-estudiantes.enabled=true}.
 * <ul>
 *   <li>El alta compartida admite personal docente y administrativo activo. La búsqueda permanece reservada al administrador.</li>
 *   <li>{@code "Usuario"} (configured student role, {@code Activo}, <b>no credential</b>) and {@code "Estudiante"} are
 *       created in one transaction: if the student row fails, no user remains.</li>
 *   <li>No password is generated, stored or returned; no mail is sent. Student access is only the DD-02 contract,
 *       which this class neither implements nor enables.</li>
 *   <li>Audited after commit on {@code prisaly.auditoria.identidad}.</li>
 * </ul>
 */
public class AltaEstudianteService {
    public static final String CODE_STUDENT_ROLE_NOT_CONFIGURED = "STUDENT_ROLE_NOT_CONFIGURED";
    private static final Logger auditoria = LoggerFactory.getLogger(AdministracionIdentidadService.LOGGER_AUDITORIA);

    private final AdministracionIdentidadService administracion;
    private final IdentityCatalogService catalogo;
    private final RolRepositorioPort roles;
    private final EstudianteRegistroPort estudiantes;
    private final TransactionTemplate transaccion;
    private final String rolEstudiante;

    public AltaEstudianteService(AdministracionIdentidadService administracion, IdentityCatalogService catalogo,
            RolRepositorioPort roles, EstudianteRegistroPort estudiantes, TransactionTemplate transaccion,
            String rolEstudiante) {
        this.administracion = Objects.requireNonNull(administracion, "administracion");
        this.catalogo = Objects.requireNonNull(catalogo, "catalogo");
        this.roles = Objects.requireNonNull(roles, "roles");
        this.estudiantes = Objects.requireNonNull(estudiantes, "estudiantes");
        this.transaccion = Objects.requireNonNull(transaccion, "transaccion");
        this.rolEstudiante = rolEstudiante == null ? "" : rolEstudiante.trim();
    }

    /** Registers a student; returns the created identifiers. */
    public EstudianteRegistrado alta(String nombre, String correo) {
        return registrar(nombre, correo, administracion.exigirAdministrador());
    }

    public EstudianteRegistrado altaPorPersonal(String nombre, String correo) {
        return registrar(nombre, correo, administracion.exigirDocenteOAdministradorParaAltaEstudiante());
    }

    private EstudianteRegistrado registrar(String nombre, String correo, UUID actor) {
        if (rolEstudiante.isEmpty() || roles.buscarPorNombre(rolEstudiante).isEmpty()) {
            throw new IdentityDomainException(CODE_STUDENT_ROLE_NOT_CONFIGURED, "Student role is not configured");
        }
        return transaccion.execute(estado -> {
            Usuario usuario = catalogo.registrarSinCredencial(nombre, correo, rolEstudiante);
            UUID idEstudiante = UUID.randomUUID();
            estudiantes.registrar(idEstudiante, usuario.getIdUsuario());
            auditarAlConfirmar(usuario.getIdUsuario(), idEstudiante, actor);
            return new EstudianteRegistrado(usuario.getIdUsuario(), idEstudiante, usuario.getNombre(),
                    usuario.getCorreo(), usuario.getEstado());
        });
    }

    /** Exact lookup by email, so the teacher can be given the {@code idEstudiante} to convoke. */
    public List<EstudianteRegistrado> buscarPorCorreo(String correo) {
        administracion.exigirAdministrador();
        return estudiantes.buscarPorCorreo(correo);
    }

    /** DC-CIERRE-DOCENTE-01: maximum rows returned by the staff search. */
    public static final int LIMITE_BUSQUEDA_PERSONAL = 20;
    /** DC-CIERRE-DOCENTE-02: a search needs some text; the roster is not browsable without a criterion. */
    public static final int MINIMO_BUSQUEDA_PERSONAL = 2;

    /**
     * DC-CIERRE-DOCENTE-01/02: whoever convokes students (an active administrator, or an active teacher with
     * GESTIONAR_SESION) searches them by name or email, 2 to 100 characters, at most 20 rows, without identifiers of
     * the user account. Read only. PRISALY has a single institution, so the scope is the institution's students.
     */
    public List<EstudianteRegistrado> buscarPorPersonal(String texto) {
        administracion.exigirPersonalQueConvocaEstudiantes();
        String t = texto == null ? "" : texto.trim();
        if (t.length() < MINIMO_BUSQUEDA_PERSONAL || t.length() > 100) {
            throw new IdentityDomainException("VALIDATION_ERROR", "El texto de búsqueda debe tener entre 2 y 100 caracteres");
        }
        return estudiantes.buscar(t, LIMITE_BUSQUEDA_PERSONAL);
    }

    private static void auditarAlConfirmar(UUID usuario, UUID estudiante, UUID actor) {
        Runnable linea = () -> auditoria.info(
                "AUDITORIA_IDENTIDAD accion=ALTA_ESTUDIANTE usuario={} estudiante={} actor={} credencial=NINGUNA",
                usuario, estudiante, actor);
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            linea.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                linea.run();
            }
        });
    }
}
