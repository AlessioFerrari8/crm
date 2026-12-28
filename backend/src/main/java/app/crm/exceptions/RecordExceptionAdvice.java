package app.crm.exceptions;

import org.springframework.core.annotation.Order;
import app.crm.i18n.Messages;
import app.crm.i18n.RequestLanguage;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

// @Order(0): vedi nota in GlobalExceptionAdvice - deve avere precedenza sul catch-all
@RestControllerAdvice
@Order(0)
@RequiredArgsConstructor
public class RecordExceptionAdvice {

    private final Messages messages;
    private final RequestLanguage language;

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<Map<String, Object>> handleApi(ApiException ex) {
        Map<String, Object> body = body(ex.getStatus(), messages.text(ex.getCode(), ex.getParams(), language.current()),
                ex.getCode());
        body.put("params", ex.getParams());
        return ResponseEntity.status(ex.getStatus()).body(body);
    }

    // "pdf" al posto di un id: quell'indirizzo non esiste. Un parametro scritto male è invece di chi chiede
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Map<String, Object>> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return handleApi(ex.getParameter().hasParameterAnnotation(PathVariable.class)
                ? new ApiException(HttpStatus.NOT_FOUND, "ADDRESS_NOT_FOUND")
                : new ApiException(HttpStatus.BAD_REQUEST, "PARAMETER_INVALID", Map.of("name", ex.getName())));
    }

    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleNotFound(NotFoundException ex) {
        return answer(HttpStatus.NOT_FOUND, ex.getMessage(), ex.getCode());
    }

    @ExceptionHandler(BadRequestException.class)
    public ResponseEntity<Map<String, Object>> handleBadRequest(BadRequestException ex) {
        return answer(HttpStatus.BAD_REQUEST, ex.getMessage(), ex.getCode());
    }

    static ResponseEntity<Map<String, Object>> answer(HttpStatus status, String message, String code) {
        return ResponseEntity.status(status).body(body(status, message, code));
    }

    private static Map<String, Object> body(HttpStatus status, String message, String code) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", Instant.now().toString());
        body.put("status", status.value());
        body.put("message", message);
        // il codice è opzionale, solo gli errori che il frontend deve tradurre ce l'hanno
        if (code != null) {
            body.put("code", code);
        }
        return body;
    }
}
