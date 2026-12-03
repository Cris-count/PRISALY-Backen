package com.prisaly.m3.presentation;

import com.prisaly.m3.application.port.RecuperacionValoresPort;
import com.prisaly.m3.application.service.RecuperacionValoresService;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * DC-CIERRE-EVALUACION-FINAL-02: «Completar valores de evaluación» de un caso publicado antes de la corrección de M3.
 * Solo existe con {@code prisaly.m3.recuperacion-valores.enabled=true} (y el contrato de esquema con V027). No es
 * edición general de casos publicados: únicamente inserta los valores que faltan, una sola vez.
 */
@RestController
@ConditionalOnProperty(prefix = "prisaly.m3.recuperacion-valores", name = "enabled", havingValue = "true")
@RequestMapping(value = "/v1/casos/{idCaso}/recuperacion-valores", produces = MediaType.APPLICATION_JSON_VALUE)
public final class CasoRecuperacionValoresController {
    private final RecuperacionValoresService service;

    public CasoRecuperacionValoresController(RecuperacionValoresService service) {
        this.service = service;
    }

    public record ValorSolicitado(String idPregunta, BigDecimal valorPregunta) { }

    public record Solicitud(String motivo, Boolean confirmacion, List<ValorSolicitado> valores) { }

    @GetMapping
    public ResponseEntity<RecuperacionValoresPort.Estado> consultar(@PathVariable("idCaso") String caso) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(service.consultar(IdentificadorCanonico.uuid(caso)));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<RecuperacionValoresPort.Resultado> completar(@PathVariable("idCaso") String caso,
            @RequestBody Solicitud solicitud) {
        UUID id = IdentificadorCanonico.uuid(caso);
        if (solicitud == null || solicitud.valores() == null) {
            throw new IllegalArgumentException("valores are required");
        }
        Map<UUID, BigDecimal> valores = new LinkedHashMap<>();
        for (ValorSolicitado v : solicitud.valores()) {
            if (v == null || v.idPregunta() == null || v.valorPregunta() == null) {
                throw new IllegalArgumentException("idPregunta and valorPregunta are required");
            }
            if (valores.put(IdentificadorCanonico.uuid(v.idPregunta()), v.valorPregunta()) != null) {
                throw new IllegalArgumentException("duplicated question");
            }
        }
        var resultado = service.completar(id, solicitud.motivo(), Boolean.TRUE.equals(solicitud.confirmacion()), valores);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(resultado);
    }
}
