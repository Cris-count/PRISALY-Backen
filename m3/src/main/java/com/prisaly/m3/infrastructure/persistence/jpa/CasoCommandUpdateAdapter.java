package com.prisaly.m3.infrastructure.persistence.jpa;

import com.prisaly.m3.application.port.CasoUpdatePort;
import com.prisaly.m3.application.update.CasoUpdateCommand;
import com.prisaly.m3.application.update.CasoUpdateCommand.*;
import com.prisaly.m3.application.update.CasoUpdateResult;
import com.prisaly.m3.application.update.RubricaDefinicionCodec;
import com.prisaly.m3.domain.rule.CasoDomainException;
import com.prisaly.m3.domain.rule.CasoValidation;
import com.prisaly.m3.domain.rule.ContenidoEvaluableLock;
import jakarta.persistence.EntityManagerFactory;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.Session;
import org.springframework.orm.jpa.EntityManagerFactoryUtils;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** M3-INC-10B. Local persistence contract; authorization must be applied by application/M1. */
@Repository
public class CasoCommandUpdateAdapter implements CasoUpdatePort {
    public static final String STALE_CASE = "STALE_CASE";
    public static final String CASE_NOT_FOUND = "CASE_NOT_FOUND";
    public static final String ELEMENT_NOT_IN_CASE = "ELEMENT_NOT_IN_CASE";
    public static final String SCENARIO_ADD_REQUIRES_DRAFT = "SCENARIO_ADD_REQUIRES_DRAFT";
    public static final String SCENARIO_ID_IN_USE = "SCENARIO_ID_IN_USE";
    public static final String SCENARIO_ORDER_IN_USE = "SCENARIO_ORDER_IN_USE";
    public static final String QUESTION_ADD_REQUIRES_DRAFT = "QUESTION_ADD_REQUIRES_DRAFT";
    public static final String QUESTION_ID_IN_USE = "QUESTION_ID_IN_USE";
    public static final String QUESTION_ORDER_IN_USE = "QUESTION_ORDER_IN_USE";
    public static final String OPTION_ADD_REQUIRES_DRAFT = "OPTION_ADD_REQUIRES_DRAFT";
    public static final String OPTION_ID_IN_USE = "OPTION_ID_IN_USE";
    public static final String RUBRIC_SAVE_REQUIRES_DRAFT = "RUBRIC_SAVE_REQUIRES_DRAFT";
    /** DC-CIERRE-FUNCIONAL-04: edit, delete or reorder of evaluable content outside a draft. */
    public static final String CONTENT_EDIT_REQUIRES_DRAFT = "CONTENT_EDIT_REQUIRES_DRAFT";
    /** DC-CIERRE-FUNCIONAL-04: a reorder must list exactly the current children of the parent. */
    public static final String ORDER_SET_MISMATCH = "ORDER_SET_MISMATCH";
    /** Temporary offset used to move orders out of the unique range before renumbering 1..n. */
    private static final int ORDEN_TEMPORAL = 1_000_000;
    private final EntityManagerFactory emf;
    private final CasoJpaAggregateReader reader;
    private final TransactionTemplate transaction;

    public CasoCommandUpdateAdapter(EntityManagerFactory emf, CasoJpaAggregateReader reader,
            PlatformTransactionManager manager) {
        this.emf = Objects.requireNonNull(emf, "emf");
        this.reader = Objects.requireNonNull(reader, "reader");
        if (!(manager instanceof JpaTransactionManager jpa) || jpa.getEntityManagerFactory() != emf) {
            throw new IllegalArgumentException("A JpaTransactionManager for the same EMF is required");
        }
        transaction = new TransactionTemplate(manager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    @Override
    public Optional<CasoUpdateResult> findById(UUID caseId) {
        return reader.findById(Objects.requireNonNull(caseId, "caseId")).map(CasoCommandUpdateAdapter::result);
    }

    @Override
    public CasoUpdateResult update(UUID caseId, String expectedFingerprint, List<CasoUpdateCommand> commands) {
        Objects.requireNonNull(caseId, "caseId");
        validateFingerprintVersion(expectedFingerprint);
        List<CasoUpdateCommand> requested = List.copyOf(commands);
        return Objects.requireNonNull(transaction.execute(status -> {
            var em = Objects.requireNonNull(EntityManagerFactoryUtils.getTransactionalEntityManager(emf));
            return em.unwrap(Session.class).doReturningWork(connection -> {
                if (connection.getAutoCommit() || connection.getTransactionIsolation() != Connection.TRANSACTION_READ_COMMITTED) {
                    throw new IllegalStateException("Update requires a real READ COMMITTED transaction");
                }
                var before = CasoTransactionalSnapshotReader.read(connection, caseId, true);
                if (before == null) { throw error(CASE_NOT_FOUND, "Case does not exist"); }
                assertOfficialContentGuards(connection);
                validateExpected(before, expectedFingerprint, requested);
                // Validate membership before the first mutation, against the locked aggregate.
                for (var command : requested) { validateMembership(before, command); }
                for (var command : requested) { apply(connection, caseId, command); }
                return result(Objects.requireNonNull(CasoTransactionalSnapshotReader.read(connection, caseId, false)));
            });
        }));
    }

    private static CasoUpdateResult result(CasoJpaAggregateSnapshot snapshot) {
        return new CasoUpdateResult(CasoPersistenceMapper.toDomain(snapshot), CasoAggregateFingerprint.of(snapshot));
    }

    static void validateFingerprintVersion(String fingerprint) {
        if (fingerprint != null && fingerprint.matches("m3-v[1-9][0-9]*:[0-9a-f]{64}")
                && !fingerprint.startsWith(CasoAggregateFingerprint.PREFIX)) {
            throw error(STALE_CASE, "Incompatible fingerprint version; reload the case before updating");
        }
        if (fingerprint == null || !fingerprint.matches(CasoAggregateFingerprint.PREFIX + "[0-9a-f]{64}")) {
            throw new IllegalArgumentException("A previously obtained m3-v2 fingerprint is required");
        }
    }

    static void validateExpected(CasoJpaAggregateSnapshot snapshot, String expected, List<CasoUpdateCommand> commands) {
        if (!CasoAggregateFingerprint.of(snapshot).equals(expected)) {
            throw error(STALE_CASE, "Aggregate changed since the precondition was obtained");
        }
        if ("Archivado".equals(snapshot.caso().estado())) {
            throw error(CasoValidation.CODE_ARCHIVED_CASE_OPERATION_PENDING, "Archived case operations are pending");
        }
        if (!commands.isEmpty() && snapshot.caso().fechaBloqueoAcademico() != null) {
            throw error(ContenidoEvaluableLock.CODE_EVALUABLE_CONTENT_LOCKED, "Scheduled case content is locked");
        }
        if (commands.stream().anyMatch(AgregarEscenarioCommand.class::isInstance)
                && !"Borrador".equals(snapshot.caso().estado())) {
            throw error(SCENARIO_ADD_REQUIRES_DRAFT, "Adding a scenario requires a draft case");
        }
        if (commands.stream().anyMatch(AgregarPreguntaCommand.class::isInstance)
                && !"Borrador".equals(snapshot.caso().estado())) {
            throw error(QUESTION_ADD_REQUIRES_DRAFT, "Adding a question requires a draft case");
        }
        if (commands.stream().anyMatch(AgregarOpcionRespuestaCommand.class::isInstance)
                && !"Borrador".equals(snapshot.caso().estado())) {
            throw error(OPTION_ADD_REQUIRES_DRAFT, "Adding an option requires a draft case");
        }
        if (commands.stream().anyMatch(GuardarRubricaCommand.class::isInstance)
                && !"Borrador".equals(snapshot.caso().estado())) {
            throw error(RUBRIC_SAVE_REQUIRES_DRAFT, "Saving a rubric requires a draft case");
        }
        if (commands.stream().anyMatch(CasoCommandUpdateAdapter::edicionDeBorrador)
                && !"Borrador".equals(snapshot.caso().estado())) {
            throw error(CONTENT_EDIT_REQUIRES_DRAFT, "Editing evaluable content requires a draft case");
        }
    }

    private static boolean edicionDeBorrador(CasoUpdateCommand command) {
        return command instanceof ActualizarOpcionCommand || command instanceof MarcarOpcionCorrectaCommand
                || command instanceof EliminarPreguntaCommand || command instanceof ReordenarPreguntasCommand
                || command instanceof ReordenarOpcionesCommand;
    }

    static void assertOfficialContentGuards(Connection connection) throws SQLException {
        // Detect missing/disabled guards rather than claim that locking Caso alone locks its children.
        try (var statement = connection.prepareStatement("""
                WITH required(table_name, trigger_name) AS (VALUES
                  ('Caso','tr_caso_contenido_f303'), ('Escenario','tr_escenario_bloqueo_f303'),
                  ('Pregunta','tr_pregunta_bloqueo_f303'), ('OpcionRespuesta','tr_opcion_bloqueo_f303'),
                  ('Rubrica','tr_rubrica_bloqueo_f303'), ('RubricaPregunta','tr_rubricapregunta_bloqueo_f303'))
                SELECT count(*) FROM required r
                  JOIN pg_class c ON c.relname = r.table_name
                  JOIN pg_namespace n ON n.oid = c.relnamespace AND n.nspname = 'public'
                  JOIN pg_trigger t ON t.tgrelid = c.oid AND t.tgname = r.trigger_name
                WHERE NOT t.tgisinternal AND t.tgenabled IN ('O','A')
                  AND current_setting('session_replication_role') = 'origin'
                  AND current_setting('transaction_isolation') = 'read committed'
                  AND current_setting('transaction_read_only') = 'off'
                """); var rows = statement.executeQuery()) {
            if (!rows.next() || rows.getInt(1) != 6) {
                throw new IllegalStateException("Update requires active F3-03 guards, origin mode and a writable READ COMMITTED transaction");
            }
        }
    }

    static void validateMembership(CasoJpaAggregateSnapshot snapshot, CasoUpdateCommand command) {
        boolean belongs = switch (command) {
            case ActualizarDatosCasoCommand ignored -> true;
            case AgregarOpcionRespuestaCommand c -> {
                if (snapshot.preguntas().stream().noneMatch(p -> p.idPregunta().equals(c.idPregunta()))) {
                    throw error(ELEMENT_NOT_IN_CASE, "Question does not exist in this case");
                }
                if (snapshot.opciones().stream().anyMatch(o -> o.idOpcion().equals(c.idOpcion()))) {
                    throw error(OPTION_ID_IN_USE, "Option UUID was already used in the initial aggregate");
                }
                // Order/correctness conflicts are checked by SQL at execution time:
                // an earlier explicit deletion in this batch may have freed them.
                yield true;
            }
            case AgregarPreguntaCommand c -> {
                if (snapshot.escenarios().stream().noneMatch(e -> e.idEscenario().equals(c.idEscenario()))) {
                    throw error(ELEMENT_NOT_IN_CASE, "Scenario does not exist in this case");
                }
                if (snapshot.preguntas().stream().anyMatch(p -> p.idPregunta().equals(c.idPregunta()))) {
                    throw error(QUESTION_ID_IN_USE, "Question UUID is already used");
                }
                if (snapshot.preguntas().stream().anyMatch(p -> p.idEscenario().equals(c.idEscenario()) && p.orden() == c.orden())) {
                    throw error(QUESTION_ORDER_IN_USE, "Question order is already used in this scenario");
                }
                yield true;
            }
            case AgregarEscenarioCommand c -> {
                if (snapshot.escenarios().stream().anyMatch(e -> e.idEscenario().equals(c.idEscenario()))) {
                    throw error(SCENARIO_ID_IN_USE, "Scenario UUID is already used");
                }
                if (snapshot.escenarios().stream().anyMatch(e -> e.orden() == c.orden())) {
                    throw error(SCENARIO_ORDER_IN_USE, "Scenario order is already used in this case");
                }
                yield true; // Parent is the existing, locked case. No caller-supplied case FK.
            }
            case ActualizarEscenarioCommand c -> snapshot.escenarios().stream().anyMatch(e -> e.idEscenario().equals(c.idEscenario()));
            case ActualizarPreguntaCommand c -> snapshot.preguntas().stream().anyMatch(p -> p.idPregunta().equals(c.idPregunta()));
            case EliminarOpcionCommand c -> snapshot.opciones().stream().anyMatch(o -> o.idOpcion().equals(c.idOpcion()));
            case GuardarRubricaCommand c -> c.preguntas().stream().allMatch(a ->
                    snapshot.preguntas().stream().anyMatch(p -> p.idPregunta().equals(a.idPregunta())));
            case ActualizarOpcionCommand c -> snapshot.opciones().stream().anyMatch(o -> o.idOpcion().equals(c.idOpcion()));
            case MarcarOpcionCorrectaCommand c -> snapshot.opciones().stream().anyMatch(o -> o.idOpcion().equals(c.idOpcion()));
            case EliminarPreguntaCommand c -> snapshot.preguntas().stream().anyMatch(p -> p.idPregunta().equals(c.idPregunta()));
            case ReordenarPreguntasCommand c -> {
                if (snapshot.escenarios().stream().noneMatch(e -> e.idEscenario().equals(c.idEscenario()))) {
                    throw error(ELEMENT_NOT_IN_CASE, "Scenario does not exist in this case");
                }
                var actuales = snapshot.preguntas().stream().filter(p -> p.idEscenario().equals(c.idEscenario()))
                        .map(CasoJpaAggregateSnapshot.PreguntaRow::idPregunta).collect(java.util.stream.Collectors.toSet());
                if (!actuales.equals(java.util.Set.copyOf(c.preguntas()))) {
                    throw error(ORDER_SET_MISMATCH, "The new order must list exactly the questions of the scenario");
                }
                yield true;
            }
            case ReordenarOpcionesCommand c -> {
                if (snapshot.preguntas().stream().noneMatch(p -> p.idPregunta().equals(c.idPregunta()))) {
                    throw error(ELEMENT_NOT_IN_CASE, "Question does not exist in this case");
                }
                var actuales = snapshot.opciones().stream().filter(o -> o.idPregunta().equals(c.idPregunta()))
                        .map(CasoJpaAggregateSnapshot.OpcionRespuestaRow::idOpcion).collect(java.util.stream.Collectors.toSet());
                if (!actuales.equals(java.util.Set.copyOf(c.opciones()))) {
                    throw error(ORDER_SET_MISMATCH, "The new order must list exactly the options of the question");
                }
                yield true;
            }
        };
        if (!belongs) { throw error(ELEMENT_NOT_IN_CASE, "Element does not exist in this case"); }
    }

    static void apply(Connection connection, UUID caseId, CasoUpdateCommand command) throws SQLException {
        switch (command) {
            case AgregarOpcionRespuestaCommand c -> {
                try (var statement = connection.prepareStatement("SELECT 1 FROM public.\"OpcionRespuesta\" WHERE \"idOpcion\" = ?")) {
                    statement.setObject(1, c.idOpcion());
                    try (var rows = statement.executeQuery()) {
                        if (rows.next()) { throw error(OPTION_ID_IN_USE, "Option UUID is already used"); }
                    }
                }
                try (var statement = connection.prepareStatement("""
                        INSERT INTO public."OpcionRespuesta" ("idOpcion", "idPregunta", "texto", "esCorrecta", "explicacion", "orden")
                        VALUES (?, ?, ?, ?, ?, ?)
                        """)) {
                    statement.setObject(1, c.idOpcion()); statement.setObject(2, c.idPregunta());
                    statement.setString(3, c.texto()); statement.setBoolean(4, c.esCorrecta());
                    statement.setString(5, c.explicacion()); statement.setInt(6, c.orden());
                    if (statement.executeUpdate() != 1) { throw new SQLException("Expected one inserted option"); }
                }
            }
            case AgregarPreguntaCommand c -> {
                // Global identity check; the PK also handles an uncommitted cross-case collision.
                try (var statement = connection.prepareStatement("SELECT 1 FROM public.\"Pregunta\" WHERE \"idPregunta\" = ?")) {
                    statement.setObject(1, c.idPregunta());
                    try (var rows = statement.executeQuery()) {
                        if (rows.next()) { throw error(QUESTION_ID_IN_USE, "Question UUID is already used"); }
                    }
                }
                try (var statement = connection.prepareStatement("""
                        INSERT INTO public."Pregunta" ("idPregunta", "idEscenario", "enunciado", "textoAyuda", "estadoEdicion", "visible", "orden")
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        """)) {
                    statement.setObject(1, c.idPregunta()); statement.setObject(2, c.idEscenario());
                    statement.setString(3, c.enunciado()); statement.setString(4, c.textoAyuda());
                    statement.setString(5, c.estadoEdicion()); statement.setBoolean(6, c.visible());
                    statement.setInt(7, c.orden());
                    if (statement.executeUpdate() != 1) { throw new SQLException("Expected one inserted question"); }
                }
            }
            case AgregarEscenarioCommand c -> {
                // Global UUID check also rejects rows belonging to another case. PK remains authoritative.
                try (var statement = connection.prepareStatement("SELECT 1 FROM public.\"Escenario\" WHERE \"idEscenario\" = ?")) {
                    statement.setObject(1, c.idEscenario());
                    try (var rows = statement.executeQuery()) {
                        if (rows.next()) { throw error(SCENARIO_ID_IN_USE, "Scenario UUID is already used"); }
                    }
                }
                try (var statement = connection.prepareStatement("""
                        INSERT INTO public."Escenario" ("idEscenario", "idCaso", "titulo", "contexto", "instrucciones", "orden")
                        VALUES (?, ?, ?, ?, ?, ?)
                        """)) {
                    statement.setObject(1, c.idEscenario()); statement.setObject(2, caseId);
                    statement.setString(3, c.titulo()); statement.setString(4, c.contexto());
                    statement.setString(5, c.instrucciones()); statement.setInt(6, c.orden());
                    if (statement.executeUpdate() != 1) { throw new SQLException("Expected one inserted scenario"); }
                }
            }
            case ActualizarDatosCasoCommand c -> change(connection, "Caso", "idCaso", caseId,
                    switch (c.campo()) {
                        case NOMBRE -> "nombre";
                        case HISTORIA -> "historia";
                        case DESARROLLO_SITUACIONAL -> "desarrolloSituacional";
                        case TIEMPO_ESTIMADO_SEGUNDOS -> "tiempoEstimadoSegundos";
                    }, c.valor());
            case ActualizarEscenarioCommand c -> change(connection, "Escenario", "idEscenario", c.idEscenario(),
                    switch (c.campo()) {
                        case TITULO -> "titulo";
                        case CONTEXTO -> "contexto";
                        case INSTRUCCIONES -> "instrucciones";
                        case ORDEN -> "orden";
                    }, c.valor());
            case ActualizarPreguntaCommand c -> change(connection, "Pregunta", "idPregunta", c.idPregunta(),
                    switch (c.campo()) {
                        case ENUNCIADO -> "enunciado";
                        case TEXTO_AYUDA -> "textoAyuda";
                        case ORDEN -> "orden";
                    }, c.valor());
            case GuardarRubricaCommand c -> guardarRubrica(connection, caseId, c);
            case EliminarOpcionCommand c -> {
                try (var statement = connection.prepareStatement("DELETE FROM public.\"OpcionRespuesta\" WHERE \"idOpcion\" = ?")) {
                    statement.setObject(1, c.idOpcion());
                    if (statement.executeUpdate() != 1) { throw error(ELEMENT_NOT_IN_CASE, "Option is no longer present"); }
                }
            }
            case ActualizarOpcionCommand c -> change(connection, "OpcionRespuesta", "idOpcion", c.idOpcion(),
                    switch (c.campo()) {
                        case TEXTO -> "texto";
                        case EXPLICACION -> "explicacion";
                    }, c.valor());
            case MarcarOpcionCorrectaCommand c -> {
                // Unmark first so ux_opcion_max_una_correcta never sees two correct options of the question.
                try (var statement = connection.prepareStatement("""
                        UPDATE public."OpcionRespuesta" SET "esCorrecta" = false
                        WHERE "esCorrecta" AND "idOpcion" <> ?
                          AND "idPregunta" = (SELECT "idPregunta" FROM public."OpcionRespuesta" WHERE "idOpcion" = ?)
                        """)) {
                    statement.setObject(1, c.idOpcion());
                    statement.setObject(2, c.idOpcion());
                    statement.executeUpdate();
                }
                try (var statement = connection.prepareStatement(
                        "UPDATE public.\"OpcionRespuesta\" SET \"esCorrecta\" = true WHERE \"idOpcion\" = ? AND NOT \"esCorrecta\"")) {
                    statement.setObject(1, c.idOpcion());
                    statement.executeUpdate();
                }
            }
            case EliminarPreguntaCommand c -> {
                // Draft only (no attempts can reference it): rubric association and options go first (FK RESTRICT).
                for (String tabla : new String[] {"RubricaPregunta", "OpcionRespuesta"}) {
                    try (var statement = connection.prepareStatement(
                            "DELETE FROM public.\"" + tabla + "\" WHERE \"idPregunta\" = ?")) {
                        statement.setObject(1, c.idPregunta());
                        statement.executeUpdate();
                    }
                }
                try (var statement = connection.prepareStatement("DELETE FROM public.\"Pregunta\" WHERE \"idPregunta\" = ?")) {
                    statement.setObject(1, c.idPregunta());
                    if (statement.executeUpdate() != 1) { throw error(ELEMENT_NOT_IN_CASE, "Question is no longer present"); }
                }
            }
            case ReordenarPreguntasCommand c -> reordenar(connection, "Pregunta", "idPregunta", "idEscenario",
                    c.idEscenario(), c.preguntas());
            case ReordenarOpcionesCommand c -> reordenar(connection, "OpcionRespuesta", "idOpcion", "idPregunta",
                    c.idPregunta(), c.opciones());
        }
    }

    /** Two phases: move every sibling out of range, then number 1..n, so the per-parent unique order never collides. */
    private static void reordenar(Connection connection, String table, String idColumn, String parentColumn,
            UUID parent, List<UUID> ids) throws SQLException {
        // Identifiers come only from the closed command switch above. Values are always bound.
        try (var statement = connection.prepareStatement("UPDATE public.\"" + table + "\" SET \"orden\" = \"orden\" + "
                + ORDEN_TEMPORAL + " WHERE \"" + parentColumn + "\" = ?")) {
            statement.setObject(1, parent);
            if (statement.executeUpdate() != ids.size()) {
                throw error(ORDER_SET_MISMATCH, "The children of the parent changed during the reorder");
            }
        }
        try (var statement = connection.prepareStatement("UPDATE public.\"" + table + "\" SET \"orden\" = ? WHERE \""
                + idColumn + "\" = ? AND \"" + parentColumn + "\" = ?")) {
            for (int i = 0; i < ids.size(); i++) {
                statement.setInt(1, i + 1);
                statement.setObject(2, ids.get(i));
                statement.setObject(3, parent);
                if (statement.executeUpdate() != 1) {
                    throw error(ORDER_SET_MISMATCH, "The children of the parent changed during the reorder");
                }
            }
        }
    }

    private static void guardarRubrica(Connection connection, UUID caseId, GuardarRubricaCommand c) throws SQLException {
        UUID idRubrica = null;
        try (var statement = connection.prepareStatement("SELECT \"idRubrica\" FROM public.\"Rubrica\" WHERE \"idCaso\" = ?")) {
            statement.setObject(1, caseId);
            try (var rows = statement.executeQuery()) {
                if (rows.next()) { idRubrica = rows.getObject(1, UUID.class); }
            }
        }
        boolean nueva = idRubrica == null;
        if (nueva) { idRubrica = UUID.randomUUID(); }
        String sql = nueva
                ? "INSERT INTO public.\"Rubrica\" (\"nombre\", \"descripcion\", \"puntajeTotal\", \"definicionEvaluacion\", \"idRubrica\", \"idCaso\") VALUES (?, ?, ?, CAST(? AS jsonb), ?, ?)"
                : "UPDATE public.\"Rubrica\" SET \"nombre\" = ?, \"descripcion\" = ?, \"puntajeTotal\" = ?, \"definicionEvaluacion\" = CAST(? AS jsonb) WHERE \"idRubrica\" = ?";
        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, c.nombre());
            statement.setString(2, c.descripcion());
            statement.setBigDecimal(3, c.puntajeTotal());
            statement.setString(4, RubricaDefinicionCodec.escribir(c.criterios()));
            statement.setObject(5, idRubrica);
            if (nueva) { statement.setObject(6, caseId); }
            if (statement.executeUpdate() != 1) { throw new SQLException("Expected one rubric row"); }
        }
        var solicitadas = c.preguntas().stream().map(AsociacionRubrica::idPregunta).collect(java.util.stream.Collectors.toSet());
        var existentes = new java.util.HashSet<UUID>();
        try (var statement = connection.prepareStatement("SELECT \"idPregunta\" FROM public.\"RubricaPregunta\" WHERE \"idRubrica\" = ?")) {
            statement.setObject(1, idRubrica);
            try (var rows = statement.executeQuery()) {
                while (rows.next()) { existentes.add(rows.getObject(1, UUID.class)); }
            }
        }
        for (UUID retirada : existentes) {
            if (solicitadas.contains(retirada)) { continue; }
            try (var statement = connection.prepareStatement("DELETE FROM public.\"RubricaPregunta\" WHERE \"idRubrica\" = ? AND \"idPregunta\" = ?")) {
                statement.setObject(1, idRubrica);
                statement.setObject(2, retirada);
                statement.executeUpdate();
            }
        }
        for (AsociacionRubrica a : c.preguntas()) {
            boolean existe = existentes.contains(a.idPregunta());
            String asociacion = existe
                    ? "UPDATE public.\"RubricaPregunta\" SET \"valorPregunta\" = ?, \"criterio\" = ? WHERE \"idRubrica\" = ? AND \"idPregunta\" = ?"
                    : "INSERT INTO public.\"RubricaPregunta\" (\"valorPregunta\", \"criterio\", \"idRubrica\", \"idPregunta\", \"idRubricaPregunta\") VALUES (?, ?, ?, ?, ?)";
            try (var statement = connection.prepareStatement(asociacion)) {
                statement.setBigDecimal(1, a.valorPregunta());
                statement.setString(2, a.criterio());
                statement.setObject(3, idRubrica);
                statement.setObject(4, a.idPregunta());
                if (!existe) { statement.setObject(5, UUID.randomUUID()); }
                statement.executeUpdate();
            }
        }
    }

    private static void change(Connection connection, String table, String idColumn, UUID id,
            String column, Object value) throws SQLException {
        // Identifiers come only from the closed command switches above. Values are always bound.
        String sql = "UPDATE public.\"" + table + "\" SET \"" + column + "\" = ? WHERE \"" + idColumn
                + "\" = ? AND \"" + column + "\" IS DISTINCT FROM ?";
        try (var statement = connection.prepareStatement(sql)) {
            statement.setObject(1, value);
            statement.setObject(2, id);
            statement.setObject(3, value);
            statement.executeUpdate(); // 0 for an unchanged value: do not fire unnecessary row triggers.
        }
    }

    private static CasoDomainException error(String code, String message) { return new CasoDomainException(code, message); }
}
