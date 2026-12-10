package edu.sga.people.domain;

/**
 * Error de una regla de negocio.
 *
 * <p>La capa de negocio no conoce HTTP: nombra la clase de fallo y la de presentacion la traduce.
 * Asi una prueba comprueba que una regla rechaza una entrada sin levantar un servidor (RNF-26).
 */
public final class PeopleException extends RuntimeException {
    public enum Kind { VALIDATION, UNAUTHENTICATED, NOT_FOUND, CONFLICT, UNAVAILABLE }

    private final transient Kind kind;
    private final String code;

    public PeopleException(Kind kind, String code, String message) {
        super(message);
        this.kind = kind;
        this.code = code;
    }

    public Kind kind() { return kind; }

    public String code() { return code; }
}
