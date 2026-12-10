package edu.sga.people.domain;

import edu.sga.people.domain.PeopleException.Kind;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/** Reglas de registro y consulta de personas. No conoce HTTP ni SQL (ADR-005). */
@Service
public class PeopleDirectory {
    public static final int MAX_PAGE_SIZE = 100;
    /** Tope de identificadores por consulta en lote: acota el coste de una peticion interna. */
    public static final int MAX_BATCH = 100;

    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final List<String> DOCUMENT_TYPES = List.of("CC", "TI", "CE", "PA");
    private static final List<String> CATEGORIES = List.of("ESTUDIANTE", "DOCENTE");
    private static final int MAX_DOCUMENT = 20;
    private static final int MAX_NAME = 60;
    private static final int MAX_EMAIL = 120;
    private static final int MAX_PHONE = 20;

    private final PersonRepository people;
    private final IdentityAccess identity;

    public PeopleDirectory(PersonRepository people, IdentityAccess identity) {
        this.people = people;
        this.identity = identity;
    }

    public PersonRepository.Page list(String search, String category, String status, int page, int pageSize) {
        return people.listing(new PersonRepository.PersonFilter(search,
                category != null && CATEGORIES.contains(category) ? category : null,
                "ACTIVO".equals(status) || "INACTIVO".equals(status) ? status : null,
                Math.max(0, page), Math.min(MAX_PAGE_SIZE, Math.max(1, pageSize))));
    }

    public Person get(long personId) {
        return people.findById(personId)
                .orElseThrow(() -> new PeopleException(Kind.NOT_FOUND, "PERSON_NOT_FOUND", "No se encontró la persona."));
    }

    /** Personas activas de una lista de identificadores, sin repetidos y acotada. */
    public List<Person> activeByIds(String rawPersonIds) {
        List<Long> ids = new ArrayList<>();
        for (String value : rawPersonIds == null ? new String[0] : rawPersonIds.split(",")) {
            if (value.isBlank()) continue;
            try {
                ids.add(Long.parseLong(value.trim()));
            } catch (NumberFormatException notANumber) {
                throw new PeopleException(Kind.VALIDATION, "VALIDATION_ERROR", "La lista de personas no es válida.");
            }
        }
        List<Long> bounded = ids.stream().distinct().limit(MAX_BATCH).toList();
        return bounded.isEmpty() ? List.of() : people.activeByIds(bounded);
    }

    public Person create(java.util.Map<String, Object> body) {
        return get(people.create(validate(body)));
    }

    public Person update(long personId, java.util.Map<String, Object> body) {
        if (!people.update(personId, validate(body))) {
            throw new PeopleException(Kind.NOT_FOUND, "PERSON_NOT_FOUND", "No se encontró la persona.");
        }
        return get(personId);
    }

    /**
     * Cambia el estado. Al dar de baja se revoca primero el acceso: si esa parte falla, la
     * persona conserva su estado en vez de quedar inactiva con la sesion todavia abierta.
     */
    public Person changeStatus(long personId, String status) {
        if (!"ACTIVO".equals(status) && !"INACTIVO".equals(status)) {
            throw new PeopleException(Kind.VALIDATION, "VALIDATION_ERROR", "Selecciona un estado válido.");
        }
        get(personId);
        if ("INACTIVO".equals(status)) identity.revokeAccessOf(personId);
        people.updateStatus(personId, status);
        return get(personId);
    }

    /** Comprueba la forma de los datos y los deja normalizados. */
    public static PersonDraft validate(java.util.Map<String, Object> body) {
        String documentType = string(body.get("documentType"));
        String documentNumber = string(body.get("documentNumber")).trim();
        String firstNames = string(body.get("firstNames")).trim();
        String lastNames = string(body.get("lastNames")).trim();
        String email = string(body.get("email")).trim().toLowerCase();
        Object rawPhone = body.get("phone");
        String phone = rawPhone == null || "".equals(rawPhone) ? null : string(rawPhone).trim();
        String category = string(body.get("category"));
        boolean valid = DOCUMENT_TYPES.contains(documentType)
                && !documentNumber.isBlank() && documentNumber.length() <= MAX_DOCUMENT
                && !firstNames.isBlank() && firstNames.length() <= MAX_NAME
                && !lastNames.isBlank() && lastNames.length() <= MAX_NAME
                && EMAIL.matcher(email).matches() && email.length() <= MAX_EMAIL
                && (phone == null || phone.length() <= MAX_PHONE)
                && CATEGORIES.contains(category);
        if (!valid) {
            throw new PeopleException(Kind.VALIDATION, "VALIDATION_ERROR",
                    "Revisa tipo y número de documento, nombres, apellidos, correo, teléfono y categoría.");
        }
        return new PersonDraft(documentType, documentNumber, firstNames, lastNames, email, phone, category);
    }

    private static String string(Object value) { return value instanceof String text ? text : ""; }
}
