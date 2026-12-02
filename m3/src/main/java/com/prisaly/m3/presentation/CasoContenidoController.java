package com.prisaly.m3.presentation;

import com.prisaly.m3.application.service.CasoContenidoService;
import com.prisaly.m3.application.update.CasoUpdateCommand;
import com.prisaly.m3.presentation.dto.CasoContenidoRequest;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Adds scenarios, questions and options to a draft case. Routes are a sprint proposal: no
 * architecture contract defines them yet. Each response carries the new ETag for the next write.
 *
 * <p>DC-CIERRE-FUNCIONAL-04: the same draft-only, If-Match protected path also edits, deletes and reorders
 * questions and options (single choice: correctness moves to one option, never to several).</p>
 */
@RestController
@RequestMapping("/v1/casos/{idCaso}")
public final class CasoContenidoController {
    private final CasoContenidoService service;
    private final CasoPatchConcurrencyContract concurrency;

    public CasoContenidoController(CasoContenidoService service, Optional<CasoPatchConcurrencyContract> concurrency) {
        this.service = service;
        this.concurrency = concurrency.orElse(null);
    }

    @PostMapping(value = "/escenarios", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, String>> escenario(@PathVariable("idCaso") String caso,
            @RequestHeader HttpHeaders headers, @RequestBody String body) {
        return ejecutar(caso, headers, () -> CasoContenidoRequest.escenario(body));
    }

    @PostMapping(value = "/escenarios/{idEscenario}/preguntas", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, String>> pregunta(@PathVariable("idCaso") String caso,
            @PathVariable("idEscenario") String escenario, @RequestHeader HttpHeaders headers,
            @RequestBody String body) {
        UUID idEscenario = IdentificadorCanonico.uuid(escenario);
        return ejecutar(caso, headers, () -> CasoContenidoRequest.pregunta(idEscenario, body));
    }

    @PostMapping(value = "/preguntas/{idPregunta}/opciones", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, String>> opcion(@PathVariable("idCaso") String caso,
            @PathVariable("idPregunta") String pregunta, @RequestHeader HttpHeaders headers,
            @RequestBody String body) {
        UUID idPregunta = IdentificadorCanonico.uuid(pregunta);
        return ejecutar(caso, headers, () -> CasoContenidoRequest.opcion(idPregunta, body));
    }

    @PatchMapping(value = "/preguntas/{idPregunta}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, String>> editarPregunta(@PathVariable("idCaso") String caso,
            @PathVariable("idPregunta") String pregunta, @RequestHeader HttpHeaders headers,
            @RequestBody String body) {
        UUID idPregunta = IdentificadorCanonico.uuid(pregunta);
        return modificar(caso, headers, idPregunta, () -> CasoContenidoRequest.edicionPregunta(idPregunta, body));
    }

    @DeleteMapping("/preguntas/{idPregunta}")
    public ResponseEntity<Map<String, String>> eliminarPregunta(@PathVariable("idCaso") String caso,
            @PathVariable("idPregunta") String pregunta, @RequestHeader HttpHeaders headers) {
        UUID idPregunta = IdentificadorCanonico.uuid(pregunta);
        return modificar(caso, headers, idPregunta,
                () -> List.of(new CasoUpdateCommand.EliminarPreguntaCommand(idPregunta)));
    }

    @PutMapping(value = "/escenarios/{idEscenario}/preguntas/orden", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, String>> ordenarPreguntas(@PathVariable("idCaso") String caso,
            @PathVariable("idEscenario") String escenario, @RequestHeader HttpHeaders headers,
            @RequestBody String body) {
        UUID idEscenario = IdentificadorCanonico.uuid(escenario);
        return modificar(caso, headers, idEscenario, () -> List.of(
                new CasoUpdateCommand.ReordenarPreguntasCommand(idEscenario, CasoContenidoRequest.orden(body))));
    }

    @PatchMapping(value = "/opciones/{idOpcion}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, String>> editarOpcion(@PathVariable("idCaso") String caso,
            @PathVariable("idOpcion") String opcion, @RequestHeader HttpHeaders headers,
            @RequestBody String body) {
        UUID idOpcion = IdentificadorCanonico.uuid(opcion);
        return modificar(caso, headers, idOpcion, () -> CasoContenidoRequest.edicionOpcion(idOpcion, body));
    }

    @DeleteMapping("/opciones/{idOpcion}")
    public ResponseEntity<Map<String, String>> eliminarOpcion(@PathVariable("idCaso") String caso,
            @PathVariable("idOpcion") String opcion, @RequestHeader HttpHeaders headers) {
        UUID idOpcion = IdentificadorCanonico.uuid(opcion);
        return modificar(caso, headers, idOpcion,
                () -> List.of(new CasoUpdateCommand.EliminarOpcionCommand(idOpcion)));
    }

    @PutMapping(value = "/preguntas/{idPregunta}/opciones/orden", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, String>> ordenarOpciones(@PathVariable("idCaso") String caso,
            @PathVariable("idPregunta") String pregunta, @RequestHeader HttpHeaders headers,
            @RequestBody String body) {
        UUID idPregunta = IdentificadorCanonico.uuid(pregunta);
        return modificar(caso, headers, idPregunta, () -> List.of(
                new CasoUpdateCommand.ReordenarOpcionesCommand(idPregunta, CasoContenidoRequest.orden(body))));
    }

    /** 200 with the new ETag and the identifier of the element that was changed. */
    private ResponseEntity<Map<String, String>> modificar(String caso, HttpHeaders headers, UUID elemento,
            Supplier<List<CasoUpdateCommand>> commands) {
        UUID id = IdentificadorCanonico.uuid(caso);
        var result = service.aplicarVarios(id, () -> {
            if (concurrency == null) { throw new CasoGestionController.HttpContractUnavailable(); }
            return concurrency.expectedFingerprint(headers);
        }, commands);
        var response = ResponseEntity.ok();
        if (concurrency instanceof CasoEtagConcurrencyContract contract) {
            response.header(HttpHeaders.ETAG, contract.etag(result.fingerprint()));
        }
        return response.body(Map.of("id", elemento.toString()));
    }

    private ResponseEntity<Map<String, String>> ejecutar(String caso, HttpHeaders headers,
            Supplier<CasoUpdateCommand> command) {
        UUID id = IdentificadorCanonico.uuid(caso);
        CasoUpdateCommand[] applied = new CasoUpdateCommand[1];
        var result = service.aplicar(id, () -> {
            if (concurrency == null) { throw new CasoGestionController.HttpContractUnavailable(); }
            return concurrency.expectedFingerprint(headers);
        }, () -> applied[0] = command.get());
        var response = ResponseEntity.status(HttpStatus.CREATED);
        if (concurrency instanceof CasoEtagConcurrencyContract contract) {
            response.header(HttpHeaders.ETAG, contract.etag(result.fingerprint()));
        }
        return response.body(Map.of("id", idDe(applied[0]).toString()));
    }

    private static UUID idDe(CasoUpdateCommand command) {
        return switch (command) {
            case CasoUpdateCommand.AgregarEscenarioCommand c -> c.idEscenario();
            case CasoUpdateCommand.AgregarPreguntaCommand c -> c.idPregunta();
            case CasoUpdateCommand.AgregarOpcionRespuestaCommand c -> c.idOpcion();
            default -> throw new IllegalStateException("Unsupported content command");
        };
    }
}
