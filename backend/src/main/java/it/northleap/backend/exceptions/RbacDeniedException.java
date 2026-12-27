package it.northleap.backend.exceptions;

public class RbacDeniedException extends RuntimeException {

    // facoltativo: solo gli errori che il frontend deve distinguere ce l'hanno
    private final String code;

    public RbacDeniedException() {
        this("Forbidden");
    }

    public RbacDeniedException(String message) {
        this(message, null);
    }

    public RbacDeniedException(String message, String code) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
