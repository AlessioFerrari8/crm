package it.northleap.backend.exceptions;

import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.util.Map;

// un errore da mostrare: il codice (AREA_MOTIVO) sceglie la frase in messages/<area>_it e _en, i parametri la riempiono.
// La frase la mette RecordExceptionAdvice, nella lingua della richiesta
@Getter
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final Map<String, Object> params;

    public ApiException(HttpStatus status, String code) {
        this(status, code, Map.of());
    }

    public ApiException(HttpStatus status, String code, Map<String, Object> params) {
        super(params.isEmpty() ? code : code + " " + params);
        this.status = status;
        this.code = code;
        this.params = params;
    }
}
