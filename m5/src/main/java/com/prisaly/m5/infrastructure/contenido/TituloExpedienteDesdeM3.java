package com.prisaly.m5.infrastructure.contenido;

import com.prisaly.m3.api.TituloCasoEstudiantilPort;
import com.prisaly.m4.api.ProgramacionParticipacionPort;
import com.prisaly.m5.application.ExpedienteNoDisponibleException;
import com.prisaly.m5.application.IntentoNoEncontradoException;
import com.prisaly.m5.application.PersistenciaIntentoException;
import com.prisaly.m5.application.ReferenciaIntento;
import com.prisaly.m5.application.acceso.IdentificadorEstudiante;
import com.prisaly.m5.application.port.RepositorioIntentos;
import java.util.UUID;
import java.util.function.BiFunction;

/**
 * DC-CIERRE-F1-01 C1: título del caso del intento con el mismo vínculo que {@link ConsultaContenidoIntentoTransaccional}
 * (M5 → M4 → M3), pero con la proyección mínima {@link TituloCasoEstudiantilPort}: no lee historia, escenarios ni
 * preguntas. No es un bean; corre dentro de la transacción de lectura del ensamblaje, después de la titularidad.
 */
public final class TituloExpedienteDesdeM3 implements BiFunction<ReferenciaIntento, IdentificadorEstudiante, String> {

    private final RepositorioIntentos intentos;
    private final ProgramacionParticipacionPort programacion;
    private final TituloCasoEstudiantilPort titulos;

    public TituloExpedienteDesdeM3(RepositorioIntentos intentos, ProgramacionParticipacionPort programacion,
            TituloCasoEstudiantilPort titulos) {
        this.intentos = intentos;
        this.programacion = programacion;
        this.titulos = titulos;
    }

    @Override
    public String apply(ReferenciaIntento intento, IdentificadorEstudiante identidadAcreditada) {
        UUID estudiante = UUID.fromString(identidadAcreditada.valor());
        var vinculo = intentos.vinculo(intento).orElseThrow(() -> new IntentoNoEncontradoException(intento));
        var contexto = programacion.consultarConvocatoria(vinculo.idConvocatoria(), estudiante)
                .orElseThrow(ExpedienteNoDisponibleException::new);
        if (!contexto.convocatoriaId().equals(vinculo.idConvocatoria()) || !contexto.estudianteId().equals(estudiante)) {
            throw new PersistenciaIntentoException("Contexto de programación inconsistente");
        }
        return titulos.tituloPublicado(contexto.casoId()).orElseThrow(ExpedienteNoDisponibleException::new);
    }
}
