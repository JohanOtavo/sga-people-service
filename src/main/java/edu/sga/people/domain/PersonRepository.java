package edu.sga.people.domain;

import java.util.List;
import java.util.Optional;

/** Acceso a personas. La capa de negocio declara lo que necesita; la de datos decide el SQL. */
public interface PersonRepository {
    Optional<Person> findById(long personId);

    Page listing(PersonFilter filter);

    List<Person> activeByIds(List<Long> personIds);

    /** @return el identificador asignado. Lanza {@link PeopleException} si el documento o correo ya existen. */
    long create(PersonDraft draft);

    /** @return false si la persona no existe. */
    boolean update(long personId, PersonDraft draft);

    void updateStatus(long personId, String status);

    record Page(List<Person> items, int total) {}

    record PersonFilter(String search, String category, String status, int page, int pageSize) {}
}
