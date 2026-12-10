package edu.sga.people.domain;

import java.time.OffsetDateTime;

/** Persona registrada en la institucion. */
public record Person(long id, String documentType, String documentNumber, String firstNames, String lastNames,
        String email, String phone, String category, String status, OffsetDateTime createdAt) {

    public boolean active() { return "ACTIVO".equals(status); }

    /** Nombre para listados: apellidos primero, como se ordenan las listas de clase. */
    public String displayName() { return lastNames + ", " + firstNames; }
}
