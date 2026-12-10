package edu.sga.people;

import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/v1/people")
public class PeopleController {
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private final JdbcTemplate jdbc;

    public PeopleController(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    static int normalizedPage(int page) { return Math.max(0, page); }

    static int normalizedPageSize(int pageSize) { return Math.min(100, Math.max(1, pageSize)); }

    @GetMapping
    public Map<String, Object> list(@RequestParam(required = false) String search,
            @RequestParam(required = false) String category, @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int pageSize,
            HttpServletRequest request) {
        requireAdmin(request);
        int safePage = normalizedPage(page);
        int safeSize = normalizedPageSize(pageSize);
        StringBuilder where = new StringBuilder(" WHERE TRUE");
        List<Object> values = new ArrayList<>();
        if (search != null && !search.isBlank()) {
            where.append(" AND (first_names ILIKE ? OR last_names ILIKE ? OR email ILIKE ? OR document_number ILIKE ?)");
            String term = "%" + search.trim() + "%";
            values.addAll(List.of(term, term, term, term));
        }
        if ("ESTUDIANTE".equals(category) || "DOCENTE".equals(category)) { where.append(" AND category=?"); values.add(category); }
        if ("ACTIVO".equals(status) || "INACTIVO".equals(status)) { where.append(" AND status=?"); values.add(status); }
        Integer total = jdbc.queryForObject("SELECT count(*) FROM person" + where, Integer.class, values.toArray());
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM person" + where + " ORDER BY created_at DESC LIMIT ? OFFSET ?",
                append(values, safeSize, safePage * safeSize).toArray());
        return Map.of("items", rows.stream().map(this::present).toList(), "page", safePage, "pageSize", safeSize, "total", total == null ? 0 : total);
    }

    @GetMapping("/{personId}")
    public Map<String, Object> get(@PathVariable long personId, HttpServletRequest request) {
        requireInternal(request);
        return present(find(personId));
    }

    @GetMapping("/internal/batch")
    public Map<String, Object> getActivePeople(@RequestParam String personIds, HttpServletRequest request) {
        requireInternal(request);
        List<Long> ids = new ArrayList<>();
        try {
            for (String value : personIds.split(",")) if (!value.isBlank()) ids.add(Long.parseLong(value));
        } catch (NumberFormatException exception) {
            fail(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "La lista de personas no es válida.");
        }
        ids = ids.stream().distinct().limit(100).toList();
        if (ids.isEmpty()) return Map.of("items", List.of());
        String placeholders = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM person WHERE status='ACTIVO' AND id IN (" + placeholders + ")", ids.toArray());
        return Map.of("items", rows.stream().map(this::present).toList());
    }

    @PostMapping
    @Transactional
    public Map<String, Object> create(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        requireAdmin(request);
        Map<String, Object> person = validate(body);
        try {
            Long id = jdbc.queryForObject("""
                    INSERT INTO person(document_type,document_number,first_names,last_names,email,phone,category)
                    VALUES(?,?,?,?,?,?,?) RETURNING id
                    """, Long.class, person.get("documentType"), person.get("documentNumber"), person.get("firstNames"),
                    person.get("lastNames"), person.get("email"), person.get("phone"), person.get("category"));
            return present(find(id));
        } catch (DuplicateKeyException exception) {
            fail(HttpStatus.CONFLICT, "PERSON_ALREADY_REGISTERED", "El documento o correo ya está asociado a otra persona.");
            return Map.of();
        }
    }

    @PatchMapping("/{personId}")
    @Transactional
    public Map<String, Object> update(@PathVariable long personId, @RequestBody Map<String, Object> body, HttpServletRequest request) {
        requireAdmin(request);
        Map<String, Object> person = validate(body);
        try {
            int updated = jdbc.update("""
                    UPDATE person SET document_type=?, document_number=?, first_names=?, last_names=?, email=?, phone=?, category=?, updated_at=now()
                    WHERE id=?
                    """, person.get("documentType"), person.get("documentNumber"), person.get("firstNames"), person.get("lastNames"),
                    person.get("email"), person.get("phone"), person.get("category"), personId);
            if (updated == 0) fail(HttpStatus.NOT_FOUND, "PERSON_NOT_FOUND", "No se encontró la persona.");
            return present(find(personId));
        } catch (DuplicateKeyException exception) {
            fail(HttpStatus.CONFLICT, "PERSON_ALREADY_REGISTERED", "El documento o correo ya está asociado a otra persona.");
            return Map.of();
        }
    }

    @PatchMapping("/{personId}/status")
    @Transactional
    public Map<String, Object> updateStatus(@PathVariable long personId, @RequestBody Map<String, Object> body, HttpServletRequest request) {
        requireAdmin(request);
        String status = string(body.get("status"));
        if (!"ACTIVO".equals(status) && !"INACTIVO".equals(status)) fail(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Selecciona un estado válido.");
        find(personId);
        if ("INACTIVO".equals(status)) synchronizeIdentityStatus(personId);
        jdbc.update("UPDATE person SET status=?, updated_at=now() WHERE id=?", status, personId);
        return present(find(personId));
    }

    private void synchronizeIdentityStatus(long personId) {
        String identityUrl = System.getenv("IDENTITY_SERVICE_URL");
        String token = System.getenv("SERVICE_API_TOKEN");
        if (identityUrl == null || token == null || token.length() < 32) {
            fail(HttpStatus.SERVICE_UNAVAILABLE, "IDENTITY_SERVICE_UNAVAILABLE", "No fue posible sincronizar el acceso de la persona.");
        }
        try {
            ServiceHttpClient.create(identityUrl).patch().uri("/v1/identity/internal/people/{id}/status", personId)
                    .header("X-SGA-Service-Token", token).body(Map.of("status", "INACTIVO")).retrieve().toBodilessEntity();
        } catch (RestClientResponseException exception) {
            fail(HttpStatus.SERVICE_UNAVAILABLE, "IDENTITY_SERVICE_UNAVAILABLE", "No fue posible sincronizar el acceso; la persona conserva su estado actual.");
        } catch (RuntimeException exception) {
            if (exception instanceof ResponseStatusException) throw exception;
            fail(HttpStatus.SERVICE_UNAVAILABLE, "IDENTITY_SERVICE_UNAVAILABLE", "No fue posible sincronizar el acceso; la persona conserva su estado actual.");
        }
    }

    private Map<String, Object> validate(Map<String, Object> body) {
        String documentType = string(body.get("documentType"));
        String documentNumber = string(body.get("documentNumber")).trim();
        String firstNames = string(body.get("firstNames")).trim();
        String lastNames = string(body.get("lastNames")).trim();
        String email = string(body.get("email")).trim().toLowerCase();
        Object rawPhone = body.get("phone");
        String phone = rawPhone == null || "".equals(rawPhone) ? null : string(rawPhone).trim();
        String category = string(body.get("category"));
        if (!List.of("CC", "TI", "CE", "PA").contains(documentType) || documentNumber.isBlank() || documentNumber.length() > 20
                || firstNames.isBlank() || firstNames.length() > 60 || lastNames.isBlank() || lastNames.length() > 60
                || !EMAIL.matcher(email).matches() || email.length() > 120 || (phone != null && phone.length() > 20)
                || !List.of("ESTUDIANTE", "DOCENTE").contains(category)) {
            fail(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Revisa tipo y número de documento, nombres, apellidos, correo, teléfono y categoría.");
        }
        Map<String, Object> result = new HashMap<>();
        result.put("documentType", documentType); result.put("documentNumber", documentNumber);
        result.put("firstNames", firstNames); result.put("lastNames", lastNames); result.put("email", email);
        result.put("phone", phone); result.put("category", category);
        return result;
    }

    private Map<String, Object> find(long id) {
        try { return jdbc.queryForMap("SELECT * FROM person WHERE id=?", id); }
        catch (org.springframework.dao.EmptyResultDataAccessException exception) {
            fail(HttpStatus.NOT_FOUND, "PERSON_NOT_FOUND", "No se encontró la persona."); return Map.of();
        }
    }

    private Map<String, Object> present(Map<String, Object> row) {
        Map<String, Object> result = new HashMap<>();
        result.put("personId", row.get("id").toString()); result.put("documentType", row.get("document_type"));
        result.put("documentNumber", row.get("document_number")); result.put("firstNames", row.get("first_names"));
        result.put("lastNames", row.get("last_names")); result.put("displayName", row.get("last_names") + ", " + row.get("first_names"));
        result.put("email", row.get("email")); result.put("phone", row.get("phone")); result.put("category", row.get("category"));
        result.put("status", row.get("status")); result.put("createdAt", row.get("created_at").toString());
        return result;
    }

    private void requireAdmin(HttpServletRequest request) {
        if (!"ADMINISTRADOR".equals(request.getHeader("X-SGA-Authorized-Role"))) {
            fail(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Inicia sesión como administrador para continuar.");
        }
    }

    private void requireInternal(HttpServletRequest request) {
        String expected = System.getenv("SERVICE_API_TOKEN");
        String supplied = request.getHeader("X-SGA-Service-Token");
        if (expected == null || expected.length() < 32 || supplied == null
                || !MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), supplied.getBytes(StandardCharsets.UTF_8))) {
            fail(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "No tienes acceso a este recurso.");
        }
    }

    private static List<Object> append(List<Object> values, Object... suffix) { List<Object> result = new ArrayList<>(values); result.addAll(List.of(suffix)); return result; }
    private static String string(Object value) { return value instanceof String text ? text : ""; }
    private static void fail(HttpStatus status, String code, String message) { throw new ResponseStatusException(status, code + "|" + message); }
}
