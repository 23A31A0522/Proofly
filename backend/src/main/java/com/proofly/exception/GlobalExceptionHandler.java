package com.proofly.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Consistent error shape for request-level failures.
 *
 * Deliberately narrow: it does NOT handle AccessDeniedException or
 * AuthenticationException, and has no catch-all for Exception. Those must
 * keep propagating to ExceptionTranslationFilter so JwtAuthenticationEntryPoint
 * and JwtAccessDeniedHandler stay responsible for 401 and 403. A catch-all
 * here would swallow them and turn every authorization failure into a 500.
 *
 * It does handle ResponseStatusException, which the services raise for 404 and
 * 409. Without that, the reason never reaches the client: Spring Boot only
 * copies it into the body when server.error.include-message is set, and the
 * only thing setting it here was spring-boot-devtools. Those messages were
 * therefore present in development and absent in production -- and under
 * MockMvc the body was empty entirely, since no ERROR dispatch runs. Building
 * the body here makes the contract the same everywhere.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    /** Bean-validation failures on @Valid request bodies. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(
            MethodArgumentNotValidException exception, WebRequest request) {

        Map<String, String> fieldErrors = new TreeMap<>();
        for (FieldError error : exception.getBindingResult().getFieldErrors()) {
            fieldErrors.putIfAbsent(error.getField(), error.getDefaultMessage());
        }

        Map<String, Object> body = baseBody(
                HttpStatus.BAD_REQUEST, "Validation failed", request);
        body.put("fieldErrors", fieldErrors);

        return ResponseEntity.badRequest().body(body);
    }

    /** Malformed JSON, or an enum value that is not one of the constants. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> handleUnreadable(
            HttpMessageNotReadableException exception, WebRequest request) {

        return ResponseEntity.badRequest().body(baseBody(
                HttpStatus.BAD_REQUEST,
                "Malformed request body",
                request));
    }

    /**
     * The 404s and 409s the service layer raises deliberately.
     *
     * getReason() is the message the service passed, which the frontend shows
     * to the user. A ResponseStatusException with no reason falls back to the
     * status phrase rather than emitting null.
     */
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, Object>> handleResponseStatus(
            ResponseStatusException exception, WebRequest request) {

        HttpStatus status = HttpStatus.valueOf(exception.getStatusCode().value());
        String reason = exception.getReason() != null && !exception.getReason().isBlank()
                ? exception.getReason()
                : status.getReasonPhrase();

        return ResponseEntity.status(status).body(baseBody(status, reason, request));
    }

    private Map<String, Object> baseBody(HttpStatus status, String message,
                                         WebRequest request) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", LocalDateTime.now().toString());
        body.put("status", status.value());
        body.put("error", status.getReasonPhrase());
        body.put("message", message);
        body.put("path", request.getDescription(false).replaceFirst("^uri=", ""));
        return body;
    }
}
