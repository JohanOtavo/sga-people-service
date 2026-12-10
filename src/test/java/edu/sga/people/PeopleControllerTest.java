package edu.sga.people;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import edu.sga.people.domain.PeopleDirectory;
import edu.sga.people.domain.PeopleException;
import edu.sga.people.domain.PeopleException.Kind;
import edu.sga.people.domain.Person;
import edu.sga.people.domain.PersonRepository;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Contrato HTTP del servicio de personas, con el negocio sustituido por dobles. */
class PeopleControllerTest {
    private static final String CUERPO = "{\"documentType\":\"CC\",\"documentNumber\":\"123\","
            + "\"firstNames\":\"Ana\",\"lastNames\":\"Gómez\",\"email\":\"a@sga.edu.co\",\"category\":\"ESTUDIANTE\"}";

    private MockMvc mvc;
    private PeopleDirectory people;
    private RequestSecurity security;

    @BeforeEach
    void setUp() {
        people = mock(PeopleDirectory.class);
        security = mock(RequestSecurity.class);
        mvc = MockMvcBuilders.standaloneSetup(new PeopleController(people, security))
                .setControllerAdvice(new ApiExceptionHandler()).build();
    }

    private static Person person() {
        return new Person(7L, "CC", "123", "Ana", "Gómez", "a@sga.edu.co", null, "ESTUDIANTE", "ACTIVO",
                OffsetDateTime.parse("2026-01-01T00:00:00Z"));
    }

    @Test
    @DisplayName("el listado devuelve items con el nombre para mostrar y la paginacion")
    void listar_devuelvePaginacion() throws Exception {
        when(people.list(any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(new PersonRepository.Page(List.of(person()), 1));

        mvc.perform(get("/v1/people?page=0&pageSize=20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].displayName").value("Gómez, Ana"))
                .andExpect(jsonPath("$.items[0].createdAt").value("2026-01-01T00:00Z"));
    }

    @Test
    @DisplayName("el tamano de pagina se acota tambien en la respuesta")
    void listar_acotaElTamano() throws Exception {
        when(people.list(any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(new PersonRepository.Page(List.of(), 0));

        mvc.perform(get("/v1/people?page=-2&pageSize=5000"))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.pageSize").value(PeopleDirectory.MAX_PAGE_SIZE));
    }

    @Test
    @DisplayName("sin rol de administrador el listado responde 401 y no consulta nada")
    void listar_sinRol_401() throws Exception {
        doThrow(new PeopleException(Kind.UNAUTHENTICATED, "UNAUTHENTICATED", "Inicia sesión como administrador para continuar."))
                .when(security).requireAdministrator(any());

        mvc.perform(get("/v1/people"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        verify(people, never()).list(any(), any(), any(), anyInt(), anyInt());
    }

    @Test
    @DisplayName("registrar una persona devuelve la ficha creada")
    void crear_devuelveLaFicha() throws Exception {
        when(people.create(any())).thenReturn(person());

        mvc.perform(post("/v1/people").contentType(MediaType.APPLICATION_JSON).content(CUERPO))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.personId").value("7"))
                .andExpect(jsonPath("$.phone").doesNotExist());
    }

    @Test
    @DisplayName("un documento repetido responde 409")
    void crear_repetido_409() throws Exception {
        when(people.create(any())).thenThrow(new PeopleException(Kind.CONFLICT, "PERSON_ALREADY_REGISTERED",
                "El documento o correo ya está asociado a otra persona."));

        mvc.perform(post("/v1/people").contentType(MediaType.APPLICATION_JSON).content(CUERPO))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PERSON_ALREADY_REGISTERED"));
    }

    @Test
    @DisplayName("datos invalidos responden 400")
    void crear_invalido_400() throws Exception {
        when(people.create(any())).thenThrow(new PeopleException(Kind.VALIDATION, "VALIDATION_ERROR", "Revisa los datos."));

        mvc.perform(post("/v1/people").contentType(MediaType.APPLICATION_JSON).content(CUERPO))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("actualizar una persona inexistente responde 404")
    void actualizar_inexistente_404() throws Exception {
        when(people.update(anyLong(), any())).thenThrow(
                new PeopleException(Kind.NOT_FOUND, "PERSON_NOT_FOUND", "No se encontró la persona."));

        mvc.perform(patch("/v1/people/404").contentType(MediaType.APPLICATION_JSON).content(CUERPO))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PERSON_NOT_FOUND"));
    }

    @Test
    @DisplayName("si el servicio de identidad no responde, la baja devuelve 503")
    void darDeBaja_identidadCaida_503() throws Exception {
        when(people.changeStatus(anyLong(), anyString())).thenThrow(new PeopleException(Kind.UNAVAILABLE,
                "IDENTITY_SERVICE_UNAVAILABLE", "No fue posible sincronizar el acceso; la persona conserva su estado actual."));

        mvc.perform(patch("/v1/people/7/status").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"INACTIVO\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("IDENTITY_SERVICE_UNAVAILABLE"));
    }

    @Test
    @DisplayName("la baja correcta devuelve la ficha y pasa el estado al negocio")
    void darDeBaja_correcta() throws Exception {
        when(people.changeStatus(7L, "INACTIVO")).thenReturn(person());

        mvc.perform(patch("/v1/people/7/status").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"INACTIVO\"}"))
                .andExpect(status().isOk());
        verify(people).changeStatus(7L, "INACTIVO");
    }

    @Test
    @DisplayName("los endpoints internos exigen el token entre servicios")
    void internos_exigenTokenDeServicio() throws Exception {
        doThrow(new PeopleException(Kind.UNAUTHENTICATED, "UNAUTHENTICATED", "No tienes acceso a este recurso."))
                .when(security).requireServiceToken(any());

        mvc.perform(get("/v1/people/7")).andExpect(status().isUnauthorized());
        mvc.perform(get("/v1/people/internal/batch?personIds=1,2")).andExpect(status().isUnauthorized());
        verify(people, never()).get(anyLong());
        verify(people, never()).activeByIds(anyString());
    }

    @Test
    @DisplayName("la consulta en lote devuelve las personas activas")
    void loteInterno_devuelveActivas() throws Exception {
        when(people.activeByIds("1,2")).thenReturn(List.of(person()));

        mvc.perform(get("/v1/people/internal/batch?personIds=1,2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].status").value("ACTIVO"));
    }

    @Test
    @DisplayName("consultar una persona por identificador devuelve su ficha")
    void consultar_devuelveLaFicha() throws Exception {
        when(people.get(7L)).thenReturn(person());

        mvc.perform(get("/v1/people/7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documentType").value("CC"))
                .andExpect(jsonPath("$.category").value("ESTUDIANTE"));
    }

    @Test
    @DisplayName("un fallo inesperado responde 500 sin filtrar detalles")
    void inesperado_500() throws Exception {
        when(people.get(anyLong())).thenThrow(new IllegalStateException("conexion jdbc rota"));

        mvc.perform(get("/v1/people/7"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("jdbc"))));
    }

    @Test
    @DisplayName("cada clase de fallo se traduce a su codigo HTTP")
    void statusOf_traduceCadaClase() {
        org.assertj.core.api.Assertions.assertThat(ApiExceptionHandler.statusOf(Kind.VALIDATION).value()).isEqualTo(400);
        org.assertj.core.api.Assertions.assertThat(ApiExceptionHandler.statusOf(Kind.UNAUTHENTICATED).value()).isEqualTo(401);
        org.assertj.core.api.Assertions.assertThat(ApiExceptionHandler.statusOf(Kind.NOT_FOUND).value()).isEqualTo(404);
        org.assertj.core.api.Assertions.assertThat(ApiExceptionHandler.statusOf(Kind.CONFLICT).value()).isEqualTo(409);
        org.assertj.core.api.Assertions.assertThat(ApiExceptionHandler.statusOf(Kind.UNAVAILABLE).value()).isEqualTo(503);
    }

    @Test
    @DisplayName("el controlador expone el tipo de error del dominio al manejador")
    void tipoDeErrorDelDominio() {
        org.assertj.core.api.Assertions.assertThat(PeopleController.domainErrorType()).isEqualTo(PeopleException.class);
        org.assertj.core.api.Assertions.assertThat(Map.of()).isEmpty();
    }
}
