package com.prisaly.m4.infrastructure.adapter;

import com.prisaly.m4.application.port.DatosEstudiantesConvocadosPort;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Reads only name and email of the given students from the official M1 tables (one SELECT, no writes). */
@Repository
@Transactional(readOnly = true)
public class DatosEstudiantesConvocadosJdbcAdapter implements DatosEstudiantesConvocadosPort {
    private static final String SQL = """
            SELECT e."idEstudiante", u."nombre", u."correo"
            FROM public."Estudiante" e
            JOIN public."Usuario" u ON u."idUsuario" = e."idUsuario"
            WHERE e."idEstudiante" IN (%s)
            """;

    private final JdbcTemplate jdbc;

    public DatosEstudiantesConvocadosJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc);
    }

    @Override
    public Map<UUID, DatosEstudiante> consultar(Collection<UUID> estudianteIds) {
        List<UUID> ids = estudianteIds == null ? List.of()
                : estudianteIds.stream().filter(Objects::nonNull).distinct().toList();
        Map<UUID, DatosEstudiante> datos = new HashMap<>();
        if (ids.isEmpty()) {
            return datos;
        }
        String marcadores = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
        jdbc.query(SQL.formatted(marcadores), rs -> {
            datos.put(rs.getObject(1, UUID.class), new DatosEstudiante(rs.getString(2), rs.getString(3)));
        }, ids.toArray());
        return datos;
    }
}
