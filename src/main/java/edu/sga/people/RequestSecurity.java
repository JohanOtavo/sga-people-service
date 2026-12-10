package edu.sga.people;

import edu.sga.people.domain.PeopleException;
import edu.sga.people.domain.PeopleException.Kind;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.stereotype.Component;

/**
 * Comprobaciones de transporte. El rol lo acredita el gateway, que es el unico que valida la
 * sesion y que borra esta cabecera si venia de fuera antes de ponerla el mismo.
 */
@Component
public class RequestSecurity {
    private static final int MIN_SERVICE_TOKEN_LENGTH = 32;

    public void requireAdministrator(HttpServletRequest request) {
        if (!"ADMINISTRADOR".equals(request.getHeader("X-SGA-Authorized-Role"))) {
            throw new PeopleException(Kind.UNAUTHENTICATED, "UNAUTHENTICATED",
                    "Inicia sesión como administrador para continuar.");
        }
    }

    /** Token compartido entre servicios, para los endpoints que no atiende un navegador. */
    public void requireServiceToken(HttpServletRequest request) {
        String expected = System.getenv("SERVICE_API_TOKEN");
        String supplied = request.getHeader("X-SGA-Service-Token");
        if (expected == null || expected.length() < MIN_SERVICE_TOKEN_LENGTH || supplied == null
                || !MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                        supplied.getBytes(StandardCharsets.UTF_8))) {
            throw new PeopleException(Kind.UNAUTHENTICATED, "UNAUTHENTICATED", "No tienes acceso a este recurso.");
        }
    }
}
