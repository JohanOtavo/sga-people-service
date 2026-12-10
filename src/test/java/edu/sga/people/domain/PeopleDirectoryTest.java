package edu.sga.people.domain;

import static org.assertj.core.api.Assertions.assertThat;

import edu.sga.people.domain.PeopleException.Kind;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Reglas de registro y consulta de personas, sin HTTP ni base de datos (RNF-26). */
class PeopleDirectoryTest {
    private InMemoryPersonRepository people;
    private RecordingIdentityAccess identity;
    private PeopleDirectory directory;

    @BeforeEach
    void setUp() {
        people = new InMemoryPersonRepository();
        identity = new RecordingIdentityAccess();
        directory = new PeopleDirectory(people, identity);
    }

    private static Map<String, Object> body() {
        Map<String, Object> body = new HashMap<>();
        body.put("documentType", "CC");
        body.put("documentNumber", "1098765432");
        body.put("firstNames", "Ana María");
        body.put("lastNames", "Gómez Ruiz");
        body.put("email", "Ana.Gomez@SGA.edu.co");
        body.put("phone", "3001234567");
        body.put("category", "ESTUDIANTE");
        return body;
    }

    @Test
    @DisplayName("registra una persona y normaliza el correo a minusculas")
    void create_normalizaElCorreo() {
        Person created = directory.create(body());

        assertThat(created.email()).isEqualTo("ana.gomez@sga.edu.co");
        assertThat(created.status()).isEqualTo("ACTIVO");
        assertThat(created.displayName()).isEqualTo("Gómez Ruiz, Ana María");
    }

    @Test
    @DisplayName("el telefono es opcional y la cadena vacia se guarda como ausente")
    void create_telefonoOpcional() {
        Map<String, Object> sinTelefono = body();
        sinTelefono.put("phone", "");

        assertThat(directory.create(sinTelefono).phone()).isNull();

        Map<String, Object> nulo = body();
        nulo.put("documentNumber", "222");
        nulo.put("email", "otra@sga.edu.co");
        nulo.put("phone", null);

        assertThat(directory.create(nulo).phone()).isNull();
    }

    @Test
    @DisplayName("rechaza tipo de documento, categoria y correo invalidos")
    void create_entradasInvalidas_rechaza() {
        assertThat(capture(() -> directory.create(with("documentType", "NIT"))).code()).isEqualTo("VALIDATION_ERROR");
        assertThat(capture(() -> directory.create(with("category", "ACUDIENTE"))).code()).isEqualTo("VALIDATION_ERROR");
        assertThat(capture(() -> directory.create(with("email", "sin-arroba"))).code()).isEqualTo("VALIDATION_ERROR");
        assertThat(capture(() -> directory.create(with("firstNames", "   "))).code()).isEqualTo("VALIDATION_ERROR");
        assertThat(capture(() -> directory.create(with("lastNames", ""))).code()).isEqualTo("VALIDATION_ERROR");
        assertThat(capture(() -> directory.create(with("documentNumber", "9".repeat(21)))).code())
                .isEqualTo("VALIDATION_ERROR");
    }

    @Test
    @DisplayName("un documento o correo repetido produce conflicto")
    void create_repetido_conflicto() {
        directory.create(body());

        IdentityAccessFreeAssertion();
        assertThat(capture(() -> directory.create(body())).kind()).isEqualTo(Kind.CONFLICT);
    }

    private void IdentityAccessFreeAssertion() {
        assertThat(identity.revoked).isEmpty();
    }

    @Test
    @DisplayName("actualizar una persona que no existe produce NOT_FOUND")
    void update_inexistente_noEncontrada() {
        assertThat(capture(() -> directory.update(404L, body())).code()).isEqualTo("PERSON_NOT_FOUND");
        assertThat(capture(() -> directory.get(404L)).kind()).isEqualTo(Kind.NOT_FOUND);
    }

    @Test
    @DisplayName("dar de baja revoca primero el acceso y despues cambia el estado")
    void changeStatus_inactivo_revocaElAcceso() {
        Person person = directory.create(body());

        Person updated = directory.changeStatus(person.id(), "INACTIVO");

        assertThat(updated.active()).isFalse();
        assertThat(identity.revoked).containsExactly(person.id());
    }

    @Test
    @DisplayName("si el acceso no se puede revocar, la persona conserva su estado")
    void changeStatus_identidadCaida_noCambiaNada() {
        Person person = directory.create(body());
        identity.available = false;

        IdentityAccessFailure(person);
    }

    private void IdentityAccessFailure(Person person) {
        assertThat(capture(() -> directory.changeStatus(person.id(), "INACTIVO")).code())
                .isEqualTo("IDENTITY_SERVICE_UNAVAILABLE");
        assertThat(people.findById(person.id()).orElseThrow().active()).isTrue();
    }

    @Test
    @DisplayName("reactivar no llama al servicio de identidad")
    void changeStatus_activo_noRevoca() {
        Person person = directory.create(body());
        directory.changeStatus(person.id(), "INACTIVO");
        identity.revoked.clear();

        directory.changeStatus(person.id(), "ACTIVO");

        assertThat(identity.revoked).isEmpty();
        assertThat(people.findById(person.id()).orElseThrow().active()).isTrue();
    }

    @Test
    @DisplayName("rechaza un estado que no existe")
    void changeStatus_estadoInvalido_rechaza() {
        Person person = directory.create(body());

        assertThat(capture(() -> directory.changeStatus(person.id(), "SUSPENDIDO")).code())
                .isEqualTo("VALIDATION_ERROR");
    }

    @Test
    @DisplayName("el tamano de pagina se acota y los filtros desconocidos se ignoran")
    void list_acotaYFiltra() {
        directory.create(body());
        Map<String, Object> docente = body();
        docente.put("documentNumber", "222");
        docente.put("email", "docente@sga.edu.co");
        docente.put("category", "DOCENTE");
        directory.create(docente);

        assertThat(directory.list(null, null, null, 0, 999).items()).hasSize(2);
        assertThat(directory.list(null, null, null, 0, 1).items()).hasSize(1);
        assertThat(directory.list(null, "DOCENTE", null, 0, 20).items()).hasSize(1);
        assertThat(directory.list(null, "ACUDIENTE", null, 0, 20).items()).hasSize(2);
        assertThat(directory.list(null, null, "SUSPENDIDO", 0, 20).items()).hasSize(2);
        assertThat(directory.list("docente@", null, null, 0, 20).items()).hasSize(1);
    }

    @Test
    @DisplayName("la consulta en lote devuelve solo las personas activas, sin repetidos")
    void activeByIds_soloActivasYSinRepetidos() {
        Person primera = directory.create(body());
        Map<String, Object> segunda = body();
        segunda.put("documentNumber", "222");
        segunda.put("email", "b@sga.edu.co");
        Person otra = directory.create(segunda);
        directory.changeStatus(otra.id(), "INACTIVO");

        var found = directory.activeByIds(primera.id() + "," + primera.id() + "," + otra.id());

        assertThat(found).singleElement().extracting(Person::id).isEqualTo(primera.id());
        assertThat(directory.activeByIds("")).isEmpty();
        assertThat(directory.activeByIds(null)).isEmpty();
    }

    @Test
    @DisplayName("una lista de personas que no son numeros se rechaza")
    void activeByIds_listaInvalida_rechaza() {
        assertThat(capture(() -> directory.activeByIds("1,abc,3")).code()).isEqualTo("VALIDATION_ERROR");
    }

    private static Map<String, Object> with(String field, Object value) {
        Map<String, Object> body = body();
        body.put(field, value);
        return body;
    }

    private static PeopleException capture(Runnable action) {
        try {
            action.run();
        } catch (PeopleException exception) {
            return exception;
        }
        throw new AssertionError("Se esperaba un PeopleException y no se lanzo ninguno.");
    }
}
