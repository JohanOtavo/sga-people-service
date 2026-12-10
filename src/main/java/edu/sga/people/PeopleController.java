package edu.sga.people;

import edu.sga.people.domain.PeopleDirectory;
import edu.sga.people.domain.PeopleException;
import edu.sga.people.domain.Person;
import edu.sga.people.domain.PersonRepository;
import jakarta.servlet.http.HttpServletRequest;
import java.util.HashMap;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Capa de presentacion del servicio de personas.
 *
 * <p>Traduce HTTP a llamadas de negocio y de vuelta. Sin SQL ni reglas: viven en
 * {@code edu.sga.people.domain}, donde se prueban sin servidor (ADR-005, RNF-26).
 */
@RestController
@RequestMapping("/v1/people")
public class PeopleController {
    private final PeopleDirectory people;
    private final RequestSecurity security;

    public PeopleController(PeopleDirectory people, RequestSecurity security) {
        this.people = people;
        this.security = security;
    }

    @GetMapping
    public Map<String, Object> list(@RequestParam(required = false) String search,
            @RequestParam(required = false) String category, @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int pageSize,
            HttpServletRequest request) {
        security.requireAdministrator(request);
        PersonRepository.Page found = people.list(search, category, status, page, pageSize);
        return Map.of("items", found.items().stream().map(PeopleController::present).toList(),
                "page", Math.max(0, page),
                "pageSize", Math.min(PeopleDirectory.MAX_PAGE_SIZE, Math.max(1, pageSize)),
                "total", found.total());
    }

    @GetMapping("/{personId}")
    public Map<String, Object> get(@PathVariable long personId, HttpServletRequest request) {
        security.requireServiceToken(request);
        return present(people.get(personId));
    }

    @GetMapping("/internal/batch")
    public Map<String, Object> getActivePeople(@RequestParam String personIds, HttpServletRequest request) {
        security.requireServiceToken(request);
        return Map.of("items", people.activeByIds(personIds).stream().map(PeopleController::present).toList());
    }

    @PostMapping
    @Transactional
    public Map<String, Object> create(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        security.requireAdministrator(request);
        return present(people.create(body));
    }

    @PatchMapping("/{personId}")
    @Transactional
    public Map<String, Object> update(@PathVariable long personId, @RequestBody Map<String, Object> body,
            HttpServletRequest request) {
        security.requireAdministrator(request);
        return present(people.update(personId, body));
    }

    @PatchMapping("/{personId}/status")
    @Transactional
    public Map<String, Object> updateStatus(@PathVariable long personId, @RequestBody Map<String, Object> body,
            HttpServletRequest request) {
        security.requireAdministrator(request);
        return present(people.changeStatus(personId, string(body.get("status"))));
    }

    private static Map<String, Object> present(Person person) {
        Map<String, Object> result = new HashMap<>();
        result.put("personId", Long.toString(person.id()));
        result.put("documentType", person.documentType());
        result.put("documentNumber", person.documentNumber());
        result.put("firstNames", person.firstNames());
        result.put("lastNames", person.lastNames());
        result.put("displayName", person.displayName());
        result.put("email", person.email());
        result.put("phone", person.phone());
        result.put("category", person.category());
        result.put("status", person.status());
        result.put("createdAt", person.createdAt() == null ? null : person.createdAt().toString());
        return result;
    }

    private static String string(Object value) { return value instanceof String text ? text : ""; }

    /** Se conserva para que el manejador de errores no deje de reconocer el tipo del dominio. */
    static Class<PeopleException> domainErrorType() { return PeopleException.class; }
}
