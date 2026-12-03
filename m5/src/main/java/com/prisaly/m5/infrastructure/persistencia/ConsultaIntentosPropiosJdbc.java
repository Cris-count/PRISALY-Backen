package com.prisaly.m5.infrastructure.persistencia;

import com.prisaly.m5.application.PersistenciaIntentoException;
import com.prisaly.m5.application.fase.FaseAcademica;
import com.prisaly.m5.application.port.ConsultaIntentosPropios;
import com.prisaly.m5.domain.intento.EstadoIntento;
import com.prisaly.m5.domain.intento.MotivoFinalizacion;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * DC-CIERRE-F1-01 C2a: adaptador JDBC de {@link ConsultaIntentosPropios}. Solo {@code SELECT} sin {@code FOR UPDATE}
 * sobre tablas de M5. Con las fases desactivadas no ejecuta ninguna sentencia sobre {@code "FaseIntento"} (tabla
 * candidata que no existe en el esquema productivo), igual que {@link RepositorioFasesJdbc}.
 */
public final class ConsultaIntentosPropiosJdbc implements ConsultaIntentosPropios {

    private static final String BASE = """
            SELECT p."idConvocatoria", i."idIntento", i."numeroIntento", i."estado", i."motivoFinalizacion",
                   i."inicio", i."limiteTemporal", i."fin"%s
            FROM public."Intento" i
            JOIN public."Participacion" p ON p."idParticipacion" = i."idParticipacion"%s
            WHERE p."idConvocatoria" = ANY (?::uuid[])
            ORDER BY p."idConvocatoria", i."numeroIntento"
            """;

    private final JdbcTemplate jdbc;
    private final boolean fases;
    private final String sql;

    public ConsultaIntentosPropiosJdbc(JdbcTemplate jdbc, boolean fasesHabilitadas) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
        this.fases = fasesHabilitadas;
        this.sql = fasesHabilitadas
                ? BASE.formatted(", f.\"fase\"",
                        "\n            LEFT JOIN public.\"FaseIntento\" f ON f.\"idIntento\" = i.\"idIntento\"")
                : BASE.formatted("", "");
    }

    @Override
    public Lectura deConvocatorias(Collection<UUID> convocatorias) {
        Objects.requireNonNull(convocatorias, "convocatorias");
        Instant ahora = jdbc.queryForObject("SELECT clock_timestamp()", OffsetDateTime.class).toInstant();
        if (convocatorias.isEmpty()) {
            return new Lectura(ahora, List.of());
        }
        String[] ids = convocatorias.stream().map(UUID::toString).toArray(String[]::new);
        return new Lectura(ahora, jdbc.query(sql, (rs, n) -> fila(rs), (Object) ids));
    }

    private Fila fila(ResultSet rs) throws SQLException {
        EstadoIntento estado = switch (rs.getString("estado")) {
            case "EnCurso" -> EstadoIntento.EN_CURSO;
            case "Finalizado" -> EstadoIntento.FINALIZADO;
            default -> throw new PersistenciaIntentoException("Estado de intento desconocido");
        };
        Optional<MotivoFinalizacion> motivo = Optional.ofNullable(rs.getString("motivoFinalizacion")).map(m -> {
            try {
                return MotivoFinalizacion.valueOf(m);
            } catch (IllegalArgumentException e) {
                throw new PersistenciaIntentoException("Motivo de finalización desconocido: " + m, e);
            }
        });
        Optional<FaseAcademica> fase = Optional.empty();
        if (fases) {
            String nombre = rs.getString("fase");
            fase = Optional.of(nombre == null ? FaseAcademica.SIN_FASES : switch (nombre) {
                case "Exploracion" -> FaseAcademica.EXPLORACION;
                case "Cuestionario" -> FaseAcademica.CUESTIONARIO;
                default -> throw new PersistenciaIntentoException("Fase desconocida");
            });
        }
        return new Fila(rs.getObject("idConvocatoria", UUID.class), rs.getObject("idIntento", UUID.class),
                rs.getInt("numeroIntento"), estado, motivo, fase, instante(rs, "inicio"), instante(rs, "limiteTemporal"),
                Optional.ofNullable(rs.getObject("fin", OffsetDateTime.class)).map(OffsetDateTime::toInstant));
    }

    private static Instant instante(ResultSet rs, String columna) throws SQLException {
        OffsetDateTime valor = rs.getObject(columna, OffsetDateTime.class);
        if (valor == null) {
            throw new PersistenciaIntentoException("Columna temporal nula: " + columna);
        }
        return valor.toInstant();
    }
}
