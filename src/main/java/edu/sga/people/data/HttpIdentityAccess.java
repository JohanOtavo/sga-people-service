package edu.sga.people.data;

import edu.sga.people.ServiceHttpClient;
import edu.sga.people.domain.IdentityAccess;
import edu.sga.people.domain.PeopleException;
import edu.sga.people.domain.PeopleException.Kind;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Revoca el acceso llamando al servicio de identidad. */
@Component
public class HttpIdentityAccess implements IdentityAccess {
    private static final int MIN_TOKEN_LENGTH = 32;

    @Override
    public void revokeAccessOf(long personId) {
        String identityUrl = System.getenv("IDENTITY_SERVICE_URL");
        String token = System.getenv("SERVICE_API_TOKEN");
        if (identityUrl == null || token == null || token.length() < MIN_TOKEN_LENGTH) {
            throw unavailable("No fue posible sincronizar el acceso de la persona.");
        }
        try {
            ServiceHttpClient.create(identityUrl).patch()
                    .uri("/v1/identity/internal/people/{id}/status", personId)
                    .header("X-SGA-Service-Token", token)
                    .body(Map.of("status", "INACTIVO")).retrieve().toBodilessEntity();
        } catch (RuntimeException exception) {
            if (exception instanceof PeopleException already) throw already;
            throw unavailable("No fue posible sincronizar el acceso; la persona conserva su estado actual.");
        }
    }

    private static PeopleException unavailable(String message) {
        return new PeopleException(Kind.UNAVAILABLE, "IDENTITY_SERVICE_UNAVAILABLE", message);
    }
}
