package com.prisaly.m3.infrastructure.persistence.jpa;

import com.prisaly.m3.application.port.RecuperacionValoresPort;
import com.prisaly.m3.application.service.CasoApplicationService;
import com.prisaly.m3.domain.rule.CasoDomainException;
import com.prisaly.m3.domain.rule.RubricaStructureValidation;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import org.hibernate.Session;
import org.springframework.orm.jpa.EntityManagerFactoryUtils;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * DC-CIERRE-EVALUACION-FINAL-02 (V027): recuperación auditada de valores faltantes. Toda la operación ocurre en una
 * transacción READ COMMITTED con el caso bloqueado ({@code FOR UPDATE}); la base vuelve a validar la elegibilidad
 * (tr_recuperacion_valida_f303r), solo admite en F303 los INSERT de esta misma transacción y comprueba al final que
 * se incorporaron exactamente los valores auditados (tr_recuperacion_completa_f303r).
 */
public class RecuperacionValoresAdapter implements RecuperacionValoresPort {
    private final EntityManagerFactory emf;
    private final TransactionTemplate transaction;
    private final TransactionTemplate lectura;

    public RecuperacionValoresAdapter(EntityManagerFactory emf, PlatformTransactionManager manager) {
        this.emf = Objects.requireNonNull(emf, "emf");
        if (!(manager instanceof JpaTransactionManager jpa) || jpa.getEntityManagerFactory() != emf) {
            throw new IllegalArgumentException("A JpaTransactionManager for the same EMF is required");
        }
        transaction = new TransactionTemplate(manager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        lectura = new TransactionTemplate(manager);
        lectura.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
        lectura.setReadOnly(true);
    }

    @Override
    public Estado consultar(String userId, UUID caso) {
        UUID usuario = usuario(userId);
        Objects.requireNonNull(caso, "caso");
        return Objects.requireNonNull(lectura.execute(status -> enConexion(c -> estado(c, usuario, caso, false))));
    }

    @Override
    public Resultado completar(String userId, UUID caso, String motivo, Map<UUID, BigDecimal> valores) {
        UUID usuario = usuario(userId);
        Objects.requireNonNull(caso, "caso");
        String justificacion = motivo == null ? "" : motivo.strip();
        int largo = justificacion.codePointCount(0, justificacion.length());
        if (largo < 10 || largo > 2000) {
            throw new IllegalArgumentException("motivo must have between 10 and 2000 characters");
        }
        if (valores == null || valores.isEmpty()) {
            throw new IllegalArgumentException("valores are required");
        }
        Map<UUID, BigDecimal> normalizados = new TreeMap<>();
        valores.forEach((pregunta, valor) -> {
            RubricaStructureValidation.requirePositiveNumeric8_2(valor);
            normalizados.put(Objects.requireNonNull(pregunta, "idPregunta"), valor.setScale(2, RoundingMode.UNNECESSARY));
        });
        return Objects.requireNonNull(transaction.execute(status -> enConexion(c -> {
            Estado estado = estado(c, usuario, caso, true);
            if (!estado.elegible()) {
                throw new CasoDomainException(estado.motivoNoElegible(), "Recovery is not applicable");
            }
            Set<UUID> faltantes = estado.preguntasSinValor().stream().map(PreguntaSinValor::idPregunta)
                    .collect(Collectors.toSet());
            if (!faltantes.equals(normalizados.keySet())) {
                throw new CasoDomainException(VALORES_DISTINTOS, "Values must cover exactly the questions without value");
            }
            UUID rubrica = rubrica(c, caso);
            UUID recuperacion = UUID.randomUUID();
            try {
                try (var st = c.prepareStatement("""
                        INSERT INTO public."RecuperacionValoresRubrica"
                          ("idRecuperacion","idCaso","idRubrica","idDocente","motivo","valores")
                        VALUES (?,?,?,?,?,?::jsonb)""")) {
                    st.setObject(1, recuperacion);
                    st.setObject(2, caso);
                    st.setObject(3, rubrica);
                    st.setObject(4, usuario);
                    st.setString(5, justificacion);
                    st.setString(6, json(normalizados));
                    st.executeUpdate();
                }
                try (var st = c.prepareStatement("""
                        INSERT INTO public."RubricaPregunta" ("idRubricaPregunta","idRubrica","idPregunta","valorPregunta","criterio")
                        VALUES (?,?,?,?,NULL)""")) {
                    for (var e : normalizados.entrySet()) {
                        st.setObject(1, UUID.randomUUID());
                        st.setObject(2, rubrica);
                        st.setObject(3, e.getKey());
                        st.setBigDecimal(4, e.getValue());
                        st.addBatch();
                    }
                    st.executeBatch();
                }
                try (var st = c.prepareStatement("SET CONSTRAINTS public.tr_recuperacion_completa_f303r IMMEDIATE")) {
                    st.execute();
                }
            } catch (SQLException rechazo) {
                if ("23514".equals(rechazo.getSQLState()) || "23505".equals(rechazo.getSQLState())) {
                    throw new CasoDomainException(RECHAZADA, "The database rejected the recovery");
                }
                throw rechazo;
            }
            if (!faltantes(c, caso, rubrica).isEmpty()) {
                throw new IllegalStateException("Recovery left questions without value");
            }
            java.time.Instant fecha;
            try (var st = c.prepareStatement("""
                    SELECT "fechaRecuperacion" FROM public."RecuperacionValoresRubrica" WHERE "idRecuperacion"=?""")) {
                st.setObject(1, recuperacion);
                try (var rs = st.executeQuery()) { rs.next(); fecha = rs.getTimestamp(1).toInstant(); }
            }
            BigDecimal total = normalizados.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                    .add(estado.totalRegistrado());
            return new Resultado(recuperacion, fecha, Map.copyOf(normalizados), total.setScale(2, RoundingMode.UNNECESSARY));
        })));
    }

    @FunctionalInterface
    private interface Trabajo<T> { T aplicar(Connection connection) throws SQLException; }

    private <T> T enConexion(Trabajo<T> trabajo) {
        var em = Objects.requireNonNull(EntityManagerFactoryUtils.getTransactionalEntityManager(emf));
        return em.unwrap(Session.class).doReturningWork(trabajo::aplicar);
    }

    private static UUID usuario(String userId) {
        if (userId == null || userId.isBlank()) { throw new IllegalArgumentException("userId is required"); }
        try {
            return UUID.fromString(userId);
        } catch (IllegalArgumentException invalido) {
            throw new CasoDomainException(CasoApplicationService.CODE_FORBIDDEN, "Recovery is not authorized");
        }
    }

    private Estado estado(Connection c, UUID usuario, UUID caso, boolean bloquear) throws SQLException {
        String titulo; String estadoCaso; UUID docente;
        try (var st = c.prepareStatement("SELECT \"nombre\",\"estado\",\"idDocente\" FROM public.\"Caso\" WHERE \"idCaso\"=?"
                + (bloquear ? " FOR UPDATE" : ""))) {
            st.setObject(1, caso);
            try (var rs = st.executeQuery()) {
                if (!rs.next()) { throw new CasoDomainException(CasoCommandUpdateAdapter.CASE_NOT_FOUND, "Case does not exist"); }
                titulo = rs.getString(1); estadoCaso = rs.getString(2); docente = rs.getObject(3, UUID.class);
            }
        }
        if (!usuario.equals(docente)) {
            throw new CasoDomainException(CasoApplicationService.CODE_FORBIDDEN, "Recovery owner mismatch");
        }
        UUID rubrica = rubrica(c, caso);
        List<PreguntaSinValor> faltan = rubrica == null ? List.of() : faltantes(c, caso, rubrica);
        int registrados = 0; BigDecimal total = BigDecimal.ZERO.setScale(2);
        if (rubrica != null) {
            try (var st = c.prepareStatement("SELECT count(*), coalesce(sum(\"valorPregunta\"),0) FROM public.\"RubricaPregunta\" WHERE \"idRubrica\"=?")) {
                st.setObject(1, rubrica);
                try (var rs = st.executeQuery()) { rs.next(); registrados = rs.getInt(1); total = rs.getBigDecimal(2).setScale(2, RoundingMode.UNNECESSARY); }
            }
        }
        int sesiones = contar(c, "SELECT count(*) FROM public.\"Sesion\" WHERE \"idCaso\"=?", caso);
        int participaciones = contar(c, """
                SELECT count(*) FROM public."Participacion" pa JOIN public."Convocatoria" co ON co."idConvocatoria"=pa."idConvocatoria"
                JOIN public."Sesion" se ON se."idSesion"=co."idSesion" WHERE se."idCaso"=?""", caso);
        int finalizados = contar(c, """
                SELECT count(*) FROM public."Intento" i JOIN public."Participacion" pa ON pa."idParticipacion"=i."idParticipacion"
                JOIN public."Convocatoria" co ON co."idConvocatoria"=pa."idConvocatoria"
                JOIN public."Sesion" se ON se."idSesion"=co."idSesion" WHERE se."idCaso"=? AND i."estado"='Finalizado'""", caso);
        long calificaciones = 0;
        if (rubrica != null) {
            try (var st = c.prepareStatement("SELECT public.prisaly_calificaciones_caso_f303r(?,?)")) {
                st.setObject(1, caso); st.setObject(2, rubrica);
                try (var rs = st.executeQuery()) { rs.next(); calificaciones = rs.getLong(1); }
            }
        }
        Previa previa = null;
        try (var st = c.prepareStatement("SELECT \"fechaRecuperacion\",\"motivo\" FROM public.\"RecuperacionValoresRubrica\" WHERE \"idCaso\"=?")) {
            st.setObject(1, caso);
            try (var rs = st.executeQuery()) {
                if (rs.next()) { Timestamp f = rs.getTimestamp(1); previa = new Previa(f.toInstant(), rs.getString(2)); }
            }
        }
        String motivo = !"Publicado".equals(estadoCaso) ? NO_PUBLICADO
                : rubrica == null ? SIN_RUBRICA
                : previa != null ? YA_REALIZADA
                : faltan.isEmpty() ? SIN_FALTANTES
                : calificaciones > 0 ? CON_CALIFICACIONES
                : null;
        return new Estado(caso, titulo, motivo == null, motivo, motivo == null ? faltan : List.of(), registrados, total,
                sesiones, participaciones, finalizados, calificaciones, previa);
    }

    private static UUID rubrica(Connection c, UUID caso) throws SQLException {
        try (var st = c.prepareStatement("SELECT \"idRubrica\" FROM public.\"Rubrica\" WHERE \"idCaso\"=?")) {
            st.setObject(1, caso);
            try (var rs = st.executeQuery()) { return rs.next() ? rs.getObject(1, UUID.class) : null; }
        }
    }

    private static List<PreguntaSinValor> faltantes(Connection c, UUID caso, UUID rubrica) throws SQLException {
        List<PreguntaSinValor> lista = new ArrayList<>();
        try (var st = c.prepareStatement("""
                SELECT q."idPregunta", q."enunciado", coalesce(e."titulo",''), e."orden", q."orden"
                FROM public.prisaly_preguntas_sin_valor_f303r(?,?) f(id)
                JOIN public."Pregunta" q ON q."idPregunta"=f.id JOIN public."Escenario" e ON e."idEscenario"=q."idEscenario"
                ORDER BY e."orden", q."orden", q."idPregunta" """)) {
            st.setObject(1, caso); st.setObject(2, rubrica);
            try (var rs = st.executeQuery()) {
                while (rs.next()) {
                    lista.add(new PreguntaSinValor(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                            rs.getInt(4), rs.getInt(5)));
                }
            }
        }
        return lista;
    }

    private static int contar(Connection c, String sql, UUID caso) throws SQLException {
        try (var st = c.prepareStatement(sql)) {
            st.setObject(1, caso);
            try (var rs = st.executeQuery()) { rs.next(); return rs.getInt(1); }
        }
    }

    /** JSON object {uuid: number}; keys are canonical lower-case UUIDs and values plain decimals (no user text). */
    static String json(Map<UUID, BigDecimal> valores) {
        Map<String, String> ordenados = new LinkedHashMap<>();
        valores.forEach((k, v) -> ordenados.put(k.toString(), v.toPlainString()));
        return ordenados.entrySet().stream().map(e -> "\"" + e.getKey() + "\":" + e.getValue())
                .collect(Collectors.joining(",", "{", "}"));
    }
}
