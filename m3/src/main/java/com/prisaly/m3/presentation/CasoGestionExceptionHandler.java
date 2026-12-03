package com.prisaly.m3.presentation;

import com.prisaly.m3.application.port.CasoAuthenticationException;
import com.prisaly.m3.domain.rule.CasoDomainException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice(assignableTypes = {CasoGestionController.class, CasoContenidoController.class,
        CasoContenidoConsultaController.class, CasoRubricaController.class, CasoPublicacionController.class,
        CasoRecuperacionValoresController.class})
public final class CasoGestionExceptionHandler {
    public record ErrorResponse(String code, String message) { }
    @ExceptionHandler(CasoAuthenticationException.class)
    public ResponseEntity<ErrorResponse> unauthenticated() { return error(401, "UNAUTHENTICATED"); }
    @ExceptionHandler({IllegalArgumentException.class, HttpMessageNotReadableException.class})
    public ResponseEntity<ErrorResponse> invalid() { return error(400, "INVALID_CASE_REQUEST"); }
    @ExceptionHandler(CasoGestionController.HttpContractUnavailable.class)
    public ResponseEntity<ErrorResponse> unavailable() { return error(503, "PATCH_HTTP_CONTRACT_UNAVAILABLE"); }
    @ExceptionHandler(CasoGestionController.IfMatchRequired.class)
    public ResponseEntity<ErrorResponse> ifMatchRequired() { return error(428, "IF_MATCH_REQUIRED"); }
    @ExceptionHandler(CasoDomainException.class)
    public ResponseEntity<ErrorResponse> domain(CasoDomainException ex) {
        return switch (ex.code()) {
            case "FORBIDDEN", "CASE_READ_DENIED" -> error(403, "FORBIDDEN");
            case "CASE_NOT_FOUND", "CASE_READ_NOT_FOUND" -> error(404, "CASE_NOT_FOUND");
            case "ELEMENT_NOT_IN_CASE", "RUBRIC_NOT_FOUND" -> error(404, ex.code());
            case "RUBRIC_SAVE_REQUIRES_DRAFT", "ALREADY_PUBLISHED", "CASE_NOT_PUBLISHED", "CASE_INCOMPLETE",
                    "INCOMPLETE_RUBRIC", "QUESTION_WEIGHTS_INCOMPLETE", "INCONSISTENT_OPTIONS", "INVALID_QUESTION" -> error(409, ex.code());
            case "SCENARIO_ID_IN_USE", "SCENARIO_ORDER_IN_USE", "QUESTION_ID_IN_USE", "QUESTION_ORDER_IN_USE",
                    "OPTION_ID_IN_USE", "CONTENT_CONFLICT" -> error(409, ex.code());
            // Under-lock draft checks: a business rejection, never a server failure (like RUBRIC_SAVE_REQUIRES_DRAFT).
            case "SCENARIO_ADD_REQUIRES_DRAFT", "QUESTION_ADD_REQUIRES_DRAFT", "OPTION_ADD_REQUIRES_DRAFT",
                    "CONTENT_EDIT_REQUIRES_DRAFT", "ORDER_SET_MISMATCH" ->
                    error(409, ex.code());
            // DC-CIERRE-EVALUACION-FINAL-02: recuperación de valores no aplicable o rechazada por la base (V027).
            case "RECOVERY_NOT_PUBLISHED", "RECOVERY_NO_RUBRIC", "RECOVERY_ALREADY_DONE", "RECOVERY_NO_MISSING_VALUES",
                    "RECOVERY_GRADES_EXIST", "RECOVERY_VALUES_MISMATCH", "RECOVERY_REJECTED" -> error(409, ex.code());
            case "STALE_CASE" -> error(412, ex.code());
            case "EVALUABLE_CONTENT_LOCKED", "ARCHIVED_CASE_OPERATION_PENDING", "CASE_NOT_EDITABLE" -> error(409, ex.code());
            case "INVALID_ESTIMATED_TIME" -> error(400, "INVALID_CASE_REQUEST");
            default -> error(500, "CASE_OPERATION_FAILED");
        };
    }
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> failure() { return error(500, "CASE_OPERATION_FAILED"); }
    private static ResponseEntity<ErrorResponse> error(int status, String code) {
        return ResponseEntity.status(status).body(new ErrorResponse(code, "Case operation could not be completed"));
    }
}
