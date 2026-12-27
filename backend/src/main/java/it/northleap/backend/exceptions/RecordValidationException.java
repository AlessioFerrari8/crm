package it.northleap.backend.exceptions;

public class RecordValidationException extends RuntimeException {

    // facoltativo: solo gli errori che il frontend deve distinguere ce l'hanno
    private final String code;

    public RecordValidationException(String message) {
        this(message, null);
    }

    public RecordValidationException(String message, String code) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
