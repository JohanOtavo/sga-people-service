package edu.sga.people.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import edu.sga.people.domain.PeopleException;
import edu.sga.people.domain.Person;
import edu.sga.people.domain.PersonDraft;
import edu.sga.people.domain.PersonRepository;
import java.util.List;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Comprueba el SQL contra un PostgreSQL real con las migraciones aplicadas. */
@Testcontainers
class PersonRepositoryIntegrationTest {
    @Container
    @SuppressWarnings("resource")
    private static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:16-alpine").withDatabaseName("people");

    private static JdbcTemplate jdbc;
    private JdbcPersonRepository people;

    @BeforeAll
    static void migrate() {
        PGSimpleDataSource dataSource = new PGSimpleDataSource();
        dataSource.setUrl(POSTGRES.getJdbcUrl());
        dataSource.setUser(POSTGRES.getUsername());
        dataSource.setPassword(POSTGRES.getPassword());
        Flyway.configure().dataSource((DataSource) dataSource).load().migrate();
        jdbc = new JdbcTemplate(dataSource);
    }

    @BeforeEach
    void setUp() {
        people = new JdbcPersonRepository(jdbc);
        jdbc.update("DELETE FROM person");
    }

    private static PersonDraft draft(String documentNumber, String email, String category) {
        return new PersonDraft("CC", documentNumber, "Ana María", "Gómez Ruiz", email, "3001234567", category);
    }

    @Test
    @DisplayName("registra una persona y la devuelve por identificador")
    void create_yConsulta() {
        long id = people.create(draft("111", "a@sga.edu.co", "ESTUDIANTE"));

        Person stored = people.findById(id).orElseThrow();

        assertThat(stored.email()).isEqualTo("a@sga.edu.co");
        assertThat(stored.status()).isEqualTo("ACTIVO");
        assertThat(stored.createdAt()).isNotNull();
        assertThat(people.findById(999_999L)).isEmpty();
    }

    @Test
    @DisplayName("el documento repetido produce conflicto, no un error interno")
    void create_documentoRepetido_conflicto() {
        people.create(draft("111", "a@sga.edu.co", "ESTUDIANTE"));

        assertThatThrownBy(() -> people.create(draft("111", "b@sga.edu.co", "DOCENTE")))
                .isInstanceOf(PeopleException.class)
                .extracting(error -> ((PeopleException) error).code()).isEqualTo("PERSON_ALREADY_REGISTERED");
    }

    @Test
    @DisplayName("el correo repetido tambien produce conflicto")
    void create_correoRepetido_conflicto() {
        people.create(draft("111", "a@sga.edu.co", "ESTUDIANTE"));

        assertThatThrownBy(() -> people.create(draft("222", "a@sga.edu.co", "DOCENTE")))
                .isInstanceOf(PeopleException.class);
    }

    @Test
    @DisplayName("actualizar devuelve falso cuando la persona no existe")
    void update_inexistente_devuelveFalso() {
        assertThat(people.update(999_999L, draft("111", "a@sga.edu.co", "ESTUDIANTE"))).isFalse();
    }

    @Test
    @DisplayName("actualizar cambia los datos y conserva el estado")
    void update_cambiaLosDatos() {
        long id = people.create(draft("111", "a@sga.edu.co", "ESTUDIANTE"));
        people.updateStatus(id, "INACTIVO");

        assertThat(people.update(id, new PersonDraft("TI", "999", "Luis", "Pérez", "luis@sga.edu.co", null, "DOCENTE")))
                .isTrue();

        Person updated = people.findById(id).orElseThrow();
        assertThat(updated.documentType()).isEqualTo("TI");
        assertThat(updated.phone()).isNull();
        assertThat(updated.category()).isEqualTo("DOCENTE");
        assertThat(updated.status()).isEqualTo("INACTIVO");
    }

    @Test
    @DisplayName("actualizar hacia un documento que ya existe produce conflicto")
    void update_haciaUnRepetido_conflicto() {
        people.create(draft("111", "a@sga.edu.co", "ESTUDIANTE"));
        long segunda = people.create(draft("222", "b@sga.edu.co", "DOCENTE"));

        assertThatThrownBy(() -> people.update(segunda, draft("111", "b@sga.edu.co", "DOCENTE")))
                .isInstanceOf(PeopleException.class);
    }

    @Test
    @DisplayName("el listado filtra por texto, categoria y estado, y pagina")
    void listing_filtraYPagina() {
        people.create(draft("111", "ana@sga.edu.co", "ESTUDIANTE"));
        people.create(new PersonDraft("CC", "222", "Luis", "Pérez", "luis@sga.edu.co", null, "DOCENTE"));
        long tercera = people.create(new PersonDraft("CC", "333", "Eva", "Díaz", "eva@sga.edu.co", null, "DOCENTE"));
        people.updateStatus(tercera, "INACTIVO");

        assertThat(people.listing(new PersonRepository.PersonFilter(null, null, null, 0, 20)).total()).isEqualTo(3);
        assertThat(people.listing(new PersonRepository.PersonFilter(null, "DOCENTE", null, 0, 20)).items()).hasSize(2);
        assertThat(people.listing(new PersonRepository.PersonFilter(null, null, "ACTIVO", 0, 20)).items()).hasSize(2);
        assertThat(people.listing(new PersonRepository.PersonFilter("Luis", null, null, 0, 20)).items()).hasSize(1);
        assertThat(people.listing(new PersonRepository.PersonFilter("333", null, null, 0, 20)).items()).hasSize(1);
        assertThat(people.listing(new PersonRepository.PersonFilter(null, null, null, 0, 2)).items()).hasSize(2);
        assertThat(people.listing(new PersonRepository.PersonFilter(null, null, null, 1, 2)).items()).hasSize(1);
    }

    @Test
    @DisplayName("la consulta en lote devuelve solo las personas activas")
    void activeByIds_soloActivas() {
        long activa = people.create(draft("111", "a@sga.edu.co", "ESTUDIANTE"));
        long inactiva = people.create(draft("222", "b@sga.edu.co", "DOCENTE"));
        people.updateStatus(inactiva, "INACTIVO");

        List<Person> found = people.activeByIds(List.of(activa, inactiva, 999_999L));

        assertThat(found).singleElement().extracting(Person::id).isEqualTo(activa);
    }
}
