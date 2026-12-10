package edu.sga.people.domain;

/** Sincronizacion del acceso con el servicio de identidad. Puerto de salida. */
public interface IdentityAccess {
    /**
     * Cierra el acceso de una persona que se da de baja. Lanza {@link PeopleException} si no se
     * pudo confirmar: la persona conserva entonces su estado, antes que quedar activa sin cuenta
     * o inactiva con la cuenta abierta.
     */
    void revokeAccessOf(long personId);
}
