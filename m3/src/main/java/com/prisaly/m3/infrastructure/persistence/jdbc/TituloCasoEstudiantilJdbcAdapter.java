package com.prisaly.m3.infrastructure.persistence.jdbc;

import com.prisaly.m3.api.TituloCasoEstudiantilPort;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** DC-CIERRE-F1-01 C1: una sola lectura de la tabla propia {@code "Caso"}; solo la columna del título. */
@Repository
public class TituloCasoEstudiantilJdbcAdapter implements TituloCasoEstudiantilPort {

    private final JdbcTemplate jdbc;

    public TituloCasoEstudiantilJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Optional<String> tituloPublicado(UUID idCaso) {
        return jdbc.queryForList("""
                SELECT "nombre" FROM public."Caso" WHERE "idCaso"=? AND "estado"='Publicado' AND "activo"=true
                """, String.class, idCaso).stream()
                .filter(titulo -> titulo != null && !titulo.isBlank())
                .findFirst();
    }
}
