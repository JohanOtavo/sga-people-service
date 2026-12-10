package edu.sga.people.domain;

import java.util.ArrayList;
import java.util.List;

/** Anota a quien se le revoco el acceso; puede simular que el servicio no responde. */
public class RecordingIdentityAccess implements IdentityAccess {
    public final List<Long> revoked = new ArrayList<>();
    public boolean available = true;

    @Override
    public void revokeAccessOf(long personId) {
        if (!available) {
            throw new PeopleException(PeopleException.Kind.UNAVAILABLE, "IDENTITY_SERVICE_UNAVAILABLE",
                    "No fue posible sincronizar el acceso; la persona conserva su estado actual.");
        }
        revoked.add(personId);
    }
}
