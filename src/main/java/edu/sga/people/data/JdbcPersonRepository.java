package edu.sga.people.data;

import edu.sga.people.domain.PeopleException;
import edu.sga.people.domain.PeopleException.Kind;
import edu.sga.people.domain.Person;
import edu.sga.people.domain.PersonDraft;
import edu.sga.people.domain.PersonRepository;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Unica clase que conoce el esquema de la tabla person. */
@Repository
public class JdbcPersonRepository implements PersonRepository {
    private final JdbcTemplate jdbc;

    public JdbcPersonRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Person> findById(long personId) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM person WHERE id=?", personId);
        return rows.isEmpty() ? Optional.empty() : Optional.of(toPerson(rows.getFirst()));
    }

    @Override
    public Page listing(PersonFilter filter) {
        StringBuilder where = new StringBuilder(" WHERE TRUE");
        List<Object> values = new ArrayList<>();
        if (filter.search() != null && !filter.search().isBlank()) {
            where.append(" AND (first_names ILIKE ? OR last_names ILIKE ? OR email ILIKE ? OR document_number ILIKE ?)");
            String term = "%" + filter.search().trim() + "%";
            values.addAll(List.of(term, term, term, term));
        }
        if (filter.category() != null) { where.append(" AND category=?"); values.add(filter.category()); }
        if (filter.status() != null) { where.append(" AND status=?"); values.add(filter.status()); }
        Integer total = jdbc.queryForObject("SELECT count(*) FROM person" + where, Integer.class, values.toArray());
        List<Object> paged = new ArrayList<>(values);
        paged.add(filter.pageSize());
        paged.add((long) filter.page() * filter.pageSize());
        List<Person> items = jdbc
                .queryForList("SELECT * FROM person" + where + " ORDER BY created_at DESC LIMIT ? OFFSET ?", paged.toArray())
                .stream().map(JdbcPersonRepository::toPerson).toList();
        return new Page(items, total == null ? 0 : total);
    }

    @Override
    public List<Person> activeByIds(List<Long> personIds) {
        String placeholders = String.join(",", Collections.nCopies(personIds.size(), "?"));
        return jdbc.queryForList("SELECT * FROM person WHERE status='ACTIVO' AND id IN (" + placeholders + ")",
                personIds.toArray()).stream().map(JdbcPersonRepository::toPerson).toList();
    }

    @Override
    public long create(PersonDraft draft) {
        try {
            Long id = jdbc.queryForObject("""
                    INSERT INTO person(document_type,document_number,first_names,last_names,email,phone,category)
                    VALUES(?,?,?,?,?,?,?) RETURNING id
                    """, Long.class, draft.documentType(), draft.documentNumber(), draft.firstNames(),
                    draft.lastNames(), draft.email(), draft.phone(), draft.category());
            if (id == null) throw new IllegalStateException("La insercion de la persona no devolvio identificador.");
            return id;
        } catch (DuplicateKeyException duplicate) {
            throw alreadyRegistered();
        }
    }

    @Override
    public boolean update(long personId, PersonDraft draft) {
        try {
            return jdbc.update("""
                    UPDATE person SET document_type=?, document_number=?, first_names=?, last_names=?,
                        email=?, phone=?, category=?, updated_at=now()
                    WHERE id=?
                    """, draft.documentType(), draft.documentNumber(), draft.firstNames(), draft.lastNames(),
                    draft.email(), draft.phone(), draft.category(), personId) > 0;
        } catch (DuplicateKeyException duplicate) {
            throw alreadyRegistered();
        }
    }

    @Override
    public void updateStatus(long personId, String status) {
        jdbc.update("UPDATE person SET status=?, updated_at=now() WHERE id=?", status, personId);
    }

    private static PeopleException alreadyRegistered() {
        return new PeopleException(Kind.CONFLICT, "PERSON_ALREADY_REGISTERED",
                "El documento o correo ya está asociado a otra persona.");
    }

    private static Person toPerson(Map<String, Object> row) {
        return new Person(((Number) row.get("id")).longValue(), (String) row.get("document_type"),
                (String) row.get("document_number"), (String) row.get("first_names"), (String) row.get("last_names"),
                (String) row.get("email"), (String) row.get("phone"), (String) row.get("category"),
                (String) row.get("status"), instant(row.get("created_at")));
    }

    /** El driver entrega timestamptz como java.sql.Timestamp; se normaliza a UTC en ISO-8601. */
    private static OffsetDateTime instant(Object value) {
        if (value == null) return null;
        if (value instanceof OffsetDateTime moment) return moment;
        if (value instanceof java.sql.Timestamp stamp) return stamp.toInstant().atOffset(ZoneOffset.UTC);
        throw new IllegalStateException("Tipo de marca de tiempo inesperado: " + value.getClass());
    }
}
