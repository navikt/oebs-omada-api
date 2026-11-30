package no.nav.oebs.api.scim;

import com.fasterxml.jackson.databind.ObjectMapper;
import no.nav.oebs.api.scim.extension.NavOebsExtension;
import no.nav.oebs.api.Application;
import no.nav.oebs.api.db.repository.KallLoggRepository;
import no.nav.oebs.api.db.repository.KallLoggRepositoryImpl;
import no.nav.oebs.api.db.repository.PlsqlProcedureRepository;
import no.nav.oebs.api.db.repository.PlsqlProcedureResult;
import no.nav.oebs.api.scim.repository.ScimGroupMembershipRepository;
import no.nav.oebs.api.scim.repository.ScimGroupRepository;
import no.nav.oebs.api.scim.repository.ScimUserRepository;
import no.nav.security.mock.oauth2.MockOAuth2Server;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpMethod;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

/**
 * Integrasjonstester for SCIM User-endepunkter.
 * Starter en lokal MockOAuth2Server som utsteder ekte JWT-tokens,
 * og mocker alle DB-lag med @MockitoBean.
 *
 * Tester:
 *  - Sikkerhet: 401 uten token
 *  - GET /scim/v2/Users (liste)
 *  - GET /scim/v2/Users/{id} (funnet / ikke funnet)
 *  - POST /scim/v2/Users
 *  - PUT  /scim/v2/Users/{id}
 *  - DELETE /scim/v2/Users/{id}
 */
@SpringBootTest(
    classes = Application.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
        "spring.autoconfigure.exclude=" +
            "org.apache.directory.scim.spring.ScimpleSpringConfiguration," +
            "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration," +
            "org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration," +
            "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration," +
            "org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration," +
            "org.springframework.boot.data.autoconfigure.web.DataWebAutoConfiguration",
        "spring.jpa.open-in-view=false"
    }
)
@ActiveProfiles("test")
class ScimUserIntegrationTest {

    private static final String FLAG_PATH = "$['" + NavOebsExtension.URN + "'].okonomibruker";

    static final MockOAuth2Server mockOAuth2Server;
    static final String TEST_ISSUER   = "azure";
    static final String TEST_AUDIENCE = "test-audience";

    static {
        mockOAuth2Server = new MockOAuth2Server();
        mockOAuth2Server.start();
    }

    @DynamicPropertySource
    static void configureOAuth(DynamicPropertyRegistry registry) {
        registry.add("no.nav.security.jwt.issuer.azure.discovery-url",
                () -> mockOAuth2Server.wellKnownUrl(TEST_ISSUER).toString());
        registry.add("no.nav.security.jwt.issuer.azure.accepted_audience",
                () -> TEST_AUDIENCE);
    }

    @AfterAll
    static void stopMockServer() {
        mockOAuth2Server.shutdown();
    }

    @MockitoBean KallLoggRepository             kallLoggRepository;
    @MockitoBean KallLoggRepositoryImpl         kallLoggRepositoryImpl;
    @MockitoBean PlsqlProcedureRepository       plsqlRepository;
    @MockitoBean ScimUserRepository             userRepository;
    @MockitoBean ScimGroupRepository            groupRepository;
    @MockitoBean ScimGroupMembershipRepository  groupMembershipRepository;

    @LocalServerPort
    int port;

    WebTestClient webTestClient;

    @BeforeEach
    void setupWebTestClient() {
        webTestClient = WebTestClient.bindToServer()
                .baseUrl("http://localhost:" + port)
                .build();
    }

    private String issueToken() {
        return mockOAuth2Server
                .issueToken(TEST_ISSUER, "test-client", TEST_AUDIENCE)
                .serialize();
    }

    private ScimUserEntity enBrukerEntity() {
        ScimUserEntity e = new ScimUserEntity();
        e.setUserId(42L);
        e.setNavId("S123456");
        e.setBrukerId("ABC1234");
        e.setForNavn("Ola");
        e.setEtterNavn("Nordmann");
        e.setNavEPost("ola@nav.no");
        e.setActiveFlag("Y");
        e.setOkonomibrukerFlag("N");
        e.setEnhetsId("1234");
        e.setArbeidsstedFylke("OSLO");
        return e;
    }

    @Test
    void getUsers_utenToken_gir401() {
        webTestClient.get().uri("/scim/v2/Users")
                .exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    void getUser_utenToken_gir401() {
        webTestClient.get().uri("/scim/v2/Users/S123456")
                .exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    void getUsers_medToken_gir200MedListResponse() {
        when(userRepository.findAllActiveUsers(any()))
                .thenReturn(new PageImpl<>(List.of(enBrukerEntity())));

        webTestClient.get().uri("/scim/v2/Users")
                .header("Authorization", "Bearer " + issueToken())
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class).value(body -> {
                    assertThat(body).contains("ListResponse");
                    assertThat(body).contains("totalResults");
                });
        verifyNoInteractions(groupMembershipRepository);
    }

    @Test
    void getUsers_tomSide_gir200MedTotalResults0() {
        when(userRepository.findAllActiveUsers(any())).thenReturn(Page.empty());

        webTestClient.get().uri("/scim/v2/Users")
                .header("Authorization", "Bearer " + issueToken())
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class).value(body ->
                        assertThat(body).contains("\"totalResults\":0"));
    }

    @Test
    void getUser_finnes_gir200MedBruker() {
        when(userRepository.findByNavId("S123456")).thenReturn(Optional.of(enBrukerEntity()));
        when(groupMembershipRepository.findByUserId(42L)).thenReturn(List.of());

        webTestClient.get().uri("/scim/v2/Users/S123456")
                .header("Authorization", "Bearer " + issueToken())
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class).value(body -> {
                    assertThat(body).contains("ABC1234");
                    assertThat(body).contains("Ola");
                });
        verify(groupMembershipRepository).findByUserId(42L);
        verifyNoMoreInteractions(groupMembershipRepository);
    }

    @Test
    void getUser_finnesIkke_gir404() {
        when(userRepository.findByNavId("UKJENT")).thenReturn(Optional.empty());

        webTestClient.get().uri("/scim/v2/Users/UKJENT")
                .header("Authorization", "Bearer " + issueToken())
                .exchange()
                .expectStatus().isNotFound();
        verifyNoInteractions(groupMembershipRepository);
    }

    @Test
    void getUser_usesInternalIdForMembershipsAndPreservesScimIds() {
        ScimGroupMembershipEntity group = new ScimGroupMembershipEntity();
        group.setUserId(42L);
        group.setScimGroupId("G10");
        group.setScimDisplayName("Gruppe");
        group.setGroupType("GROUP");
        ScimGroupMembershipEntity responsibility = new ScimGroupMembershipEntity();
        responsibility.setUserId(42L);
        responsibility.setScimGroupId("A20");
        responsibility.setScimDisplayName("Ansvar");
        responsibility.setGroupType("RESPONSIBILITY");
        when(userRepository.findByNavId("S123456")).thenReturn(Optional.of(enBrukerEntity()));
        when(groupMembershipRepository.findByUserId(42L)).thenReturn(List.of(group, responsibility));

        webTestClient.get().uri("/scim/v2/Users/S123456")
                .header("Authorization", "Bearer " + issueToken())
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.id").isEqualTo("S123456")
                .jsonPath("$.externalId").isEqualTo("ABC1234")
                .jsonPath("$.userName").isEqualTo("ABC1234")
                .jsonPath("$.groups.length()").isEqualTo(2)
                .jsonPath("$.groups[0].value").isEqualTo("G10")
                .jsonPath("$.groups[0].display").isEqualTo("Gruppe")
                .jsonPath("$.groups[0]['$ref']").isEqualTo("http://localhost:8080/scim/v2/Groups/G10")
                .jsonPath("$.groups[1].value").isEqualTo("A20")
                .jsonPath("$.groups[1].display").isEqualTo("Ansvar")
                .jsonPath("$.groups[1]['$ref']").isEqualTo("http://localhost:8080/scim/v2/Groups/A20");

        verify(userRepository).findByNavId("S123456");
        verify(groupMembershipRepository).findByUserId(42L);
        verifyNoMoreInteractions(groupMembershipRepository);
    }

    @ParameterizedTest
    @CsvSource({"Y,true", "N,false"})
    void getUser_returnsDatabaseFlag(String flag, boolean expected) {
        ScimUserEntity entity = enBrukerEntity();
        entity.setOkonomibrukerFlag(flag);
        when(userRepository.findByNavId("S123456")).thenReturn(Optional.of(entity));
        when(groupMembershipRepository.findByUserId(42L)).thenReturn(List.of());

        webTestClient.get().uri("/scim/v2/Users/S123456")
                .header("Authorization", "Bearer " + issueToken())
                .exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath(FLAG_PATH).isEqualTo(expected);
    }

    @Test
    void getUsers_includesBothFlagsAndPermisjon() {
        ScimUserEntity economy = enBrukerEntity();
        economy.setOkonomibrukerFlag("Y");
        ScimUserEntity other = enBrukerEntity();
        other.setUserId(43L);
        other.setNavId("S123457");
        other.setBrukerId("ABC1235");
        other.setActiveFlag("N");
        other.setPermisjon("PERMISJON");
        when(userRepository.findAllActiveUsers(any())).thenReturn(new PageImpl<>(List.of(economy, other)));

        webTestClient.get().uri("/scim/v2/Users")
                .header("Authorization", "Bearer " + issueToken())
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.totalResults").isEqualTo(2)
                .jsonPath("$.Resources.length()").isEqualTo(2)
                .jsonPath("$.Resources[0]['" + NavOebsExtension.URN + "'].okonomibruker").isEqualTo(true)
                .jsonPath("$.Resources[1]['" + NavOebsExtension.URN + "'].okonomibruker").isEqualTo(false)
                .jsonPath("$.Resources[1].active").isEqualTo(false);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"X"})
    void getUser_invalidDatabaseFlag_returns500(String flag) {
        ScimUserEntity entity = enBrukerEntity();
        entity.setOkonomibrukerFlag(flag);
        when(userRepository.findByNavId("S123456")).thenReturn(Optional.of(entity));
        when(groupMembershipRepository.findByUserId(42L)).thenReturn(List.of());

        webTestClient.get().uri("/scim/v2/Users/S123456")
                .header("Authorization", "Bearer " + issueToken())
                .exchange()
                .expectStatus().is5xxServerError();
    }

    @Test
    void getUsers_invalidDatabaseFlag_returns500() {
        ScimUserEntity entity = enBrukerEntity();
        entity.setOkonomibrukerFlag(null);
        when(userRepository.findAllActiveUsers(any())).thenReturn(new PageImpl<>(List.of(entity)));

        webTestClient.get().uri("/scim/v2/Users")
                .header("Authorization", "Bearer " + issueToken())
                .exchange()
                .expectStatus().is5xxServerError();
    }

    @Test
    void schemas_marksOkonomibrukerReadOnly() {
        webTestClient.get().uri("/scim/v2/Schemas/" + NavOebsExtension.URN)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.attributes[?(@.name == 'okonomibruker')].type")
                .value(value -> assertThat(value).isEqualTo(List.of("boolean")))
                .jsonPath("$.attributes[?(@.name == 'okonomibruker')].mutability")
                .value(value -> assertThat(value).isEqualTo(List.of("readOnly")));
    }

    @Test
    void openApi_marksOkonomibrukerReadOnly() {
        webTestClient.get().uri("/v3/api-docs")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.components.schemas.NavOebsExtension.properties.okonomibruker.readOnly")
                .isEqualTo(true);
    }

    @ParameterizedTest
    @CsvSource({"POST,true", "POST,false", "PUT,true", "PUT,false"})
    void write_preservesInboundFlagButReturnsDatabaseFlag(String method, boolean inbound) throws Exception {
        ScimUserEntity entity = enBrukerEntity();
        entity.setOkonomibrukerFlag(inbound ? "N" : "Y");
        when(userRepository.findByNavId("S123456")).thenReturn(Optional.of(entity));
        when(groupMembershipRepository.findByUserId(42L)).thenReturn(List.of());
        when(plsqlRepository.executeInOutProcedure(any(), any(), any()))
                .thenReturn(new PlsqlProcedureResult(null, 0, null, null, "0"));

        writeUser(method, inbound)
                .expectStatus().isEqualTo("POST".equals(method) ? 201 : 200)
                .expectBody().jsonPath(FLAG_PATH).isEqualTo(!inbound);

        assertTransportFlag(inbound);
    }

    @ParameterizedTest
    @CsvSource({"POST,false", "POST,true", "PUT,false", "PUT,true"})
    void write_fallbackOmitsFlagButPreservesTransport(String method, boolean lookupFails) throws Exception {
        when(plsqlRepository.executeInOutProcedure(any(), any(), any()))
                .thenReturn(new PlsqlProcedureResult(null, 0, null, null, "0"));
        if (lookupFails) {
            when(userRepository.findByNavId("S123456")).thenThrow(new IllegalStateException("View unavailable"));
        } else {
            when(userRepository.findByNavId("S123456")).thenReturn(Optional.empty());
        }

        writeUser(method, true)
                .expectStatus().isEqualTo("POST".equals(method) ? 201 : 200)
                .expectBody().jsonPath(FLAG_PATH).doesNotHaveJsonPath();

        assertTransportFlag(true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT"})
    void write_invalidDatabaseFlag_doesNotReturnFallback(String method) {
        ScimUserEntity entity = enBrukerEntity();
        entity.setOkonomibrukerFlag(null);
        when(userRepository.findByNavId("S123456")).thenReturn(Optional.of(entity));
        when(groupMembershipRepository.findByUserId(42L)).thenReturn(List.of());
        when(plsqlRepository.executeInOutProcedure(any(), any(), any()))
                .thenReturn(new PlsqlProcedureResult(null, 0, null, null, "0"));

        writeUser(method, true).expectStatus().is5xxServerError();
    }

    private WebTestClient.ResponseSpec writeUser(String method, boolean flag) {
        String body = """
                {
                  "schemas": ["urn:ietf:params:scim:schemas:core:2.0:User", "%s"],
                  "id": "S123456",
                  "userName": "ABC1234",
                  "%s": {"okonomibruker": %s, "fullmakt": "SAKSBEHANDLER"}
                }
                """.formatted(NavOebsExtension.URN, NavOebsExtension.URN, flag);
        return webTestClient.method(HttpMethod.valueOf(method))
                .uri("POST".equals(method) ? "/scim/v2/Users" : "/scim/v2/Users/S123456")
                .header("Authorization", "Bearer " + issueToken())
                .contentType(MediaType.parseMediaType("application/scim+json"))
                .bodyValue(body)
                .exchange();
    }

    private void assertTransportFlag(boolean expected) throws Exception {
        ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
        verify(plsqlRepository).executeInOutProcedure(any(), any(), message.capture());
        var extension = new ObjectMapper().readTree(message.getValue()).path(NavOebsExtension.URN);
        assertThat(extension.path("okonomibruker").isBoolean()).isTrue();
        assertThat(extension.path("okonomibruker").booleanValue()).isEqualTo(expected);
        assertThat(extension.path("fullmakt").asText()).isEqualTo("SAKSBEHANDLER");
    }

    @Test
    void createUser_medToken_gir201() {
        when(plsqlRepository.executeInOutProcedure(any(), any(), any()))
                .thenReturn(new PlsqlProcedureResult(null, 0, null, null, "0"));

        String body = """
            {
              "schemas": ["urn:ietf:params:scim:schemas:core:2.0:User"],
              "id": "S123456",
              "userName": "ABC1234",
              "active": true,
              "name": { "givenName": "Ola", "familyName": "Nordmann" }
            }
            """;

        webTestClient.post().uri("/scim/v2/Users")
                .header("Authorization", "Bearer " + issueToken())
                .contentType(MediaType.parseMediaType("application/scim+json"))
                .bodyValue(body)
                .exchange()
                .expectStatus().isCreated();
    }

    @Test
    void updateUser_medToken_gir200() {
        when(plsqlRepository.executeInOutProcedure(any(), any(), any()))
                .thenReturn(new PlsqlProcedureResult(null, 0, null, null, "0"));

        String body = """
            {
              "schemas": ["urn:ietf:params:scim:schemas:core:2.0:User"],
              "id": "S123456",
              "userName": "ABC1234",
              "active": true,
              "name": { "givenName": "Ola", "familyName": "Nordmann" }
            }
            """;

        webTestClient.put().uri("/scim/v2/Users/S123456")
                .header("Authorization", "Bearer " + issueToken())
                .contentType(MediaType.parseMediaType("application/scim+json"))
                .bodyValue(body)
                .exchange()
                .expectStatus().isOk();
    }

    @Test
    void deleteUser_medToken_gir204() {
        when(plsqlRepository.executeInOutProcedure(any(), any(), any()))
                .thenReturn(new PlsqlProcedureResult(null, 0, null, null, "0"));

        webTestClient.delete().uri("/scim/v2/Users/S123456")
                .header("Authorization", "Bearer " + issueToken())
                .exchange()
                .expectStatus().isNoContent();
    }
}
