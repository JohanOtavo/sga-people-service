package edu.sga.people.domain;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

/** Personas en memoria: deja ejercitar las reglas sin base de datos (RNF-26). */
public class InMemoryPersonRepository implements PersonRepository {
    private final Map<Long, Person> people = new LinkedHashMap<>();
    private final AtomicLong sequence = new AtomicLong();

    @Override
    public Optional<Person> findById(long personId) {
        return Optional.ofNullable(people.get(personId));
    }

    @Override
    public Page listing(PersonFilter filter) {
        List<Person> matching = people.values().stream()
                .filter(person -> filter.search() == null || filter.search().isBlank()
                        || (person.firstNames() + person.lastNames() + person.email() + person.documentNumber())
                                .toLowerCase().contains(filter.search().trim().toLowerCase()))
                .filter(person -> filter.category() == null || filter.category().equals(person.category()))
                .filter(person -> filter.status() == null || filter.status().equals(person.status()))
                .sorted(Comparator.comparing(Person::createdAt).reversed())
                .toList();
        int from = Math.min(filter.page() * filter.pageSize(), matching.size());
        int to = Math.min(from + filter.pageSize(), matching.size());
        return new Page(new ArrayList<>(matching.subList(from, to)), matching.size());
    }

    @Override
    public List<Person> activeByIds(List<Long> personIds) {
        return personIds.stream().map(people::get)
                .filter(person -> person != null && person.active()).toList();
    }

    @Override
    public long create(PersonDraft draft) {
        requireUnique(draft, 0L);
        long id = sequence.incrementAndGet();
        people.put(id, new Person(id, draft.documentType(), draft.documentNumber(), draft.firstNames(),
                draft.lastNames(), draft.email(), draft.phone(), draft.category(), "ACTIVO",
                OffsetDateTime.now().plusSeconds(id)));
        return id;
    }

    @Override
    public boolean update(long personId, PersonDraft draft) {
        if (!people.containsKey(personId)) return false;
        requireUnique(draft, personId);
        Person existing = people.get(personId);
        people.put(personId, new Person(personId, draft.documentType(), draft.documentNumber(), draft.firstNames(),
                draft.lastNames(), draft.email(), draft.phone(), draft.category(), existing.status(),
                existing.createdAt()));
        return true;
    }

    @Override
    public void updateStatus(long personId, String status) {
        people.computeIfPresent(personId, (id, person) -> new Person(person.id(), person.documentType(),
                person.documentNumber(), person.firstNames(), person.lastNames(), person.email(), person.phone(),
                person.category(), status, person.createdAt()));
    }

    /** El esquema real tiene claves unicas sobre documento y correo; el doble las respeta. */
    private void requireUnique(PersonDraft draft, long exceptId) {
        boolean taken = people.values().stream().anyMatch(person -> person.id() != exceptId
                && (person.documentNumber().equals(draft.documentNumber()) || person.email().equals(draft.email())));
        if (taken) {
            throw new PeopleException(PeopleException.Kind.CONFLICT, "PERSON_ALREADY_REGISTERED",
                    "El documento o correo ya está asociado a otra persona.");
        }
    }
}
