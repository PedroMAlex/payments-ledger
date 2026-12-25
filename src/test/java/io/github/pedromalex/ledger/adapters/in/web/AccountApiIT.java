package io.github.pedromalex.ledger.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.pedromalex.ledger.support.AdminBootstrap;
import io.github.pedromalex.ledger.support.IntegrationTest;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Opening an account and reading its balances through the HTTP API, as the client that owns the account
 * (PRD #3, stories 1 to 3; threat T4; seam 1).
 */
class AccountApiIT extends IntegrationTest {

    private static final String CPF = "52998224725";
    private static final String MARIA = """
            {"holderName": "Maria Silva", "document": "52998224725", "currency": "BRL"}
            """;

    private final HttpClient http = HttpClient.newHttpClient();

    @Autowired
    private JdbcClient jdbc;

    @LocalServerPort
    private int port;

    // Every test runs as a client of its own, so no test sees another's accounts.
    private String clientKey;

    @BeforeEach
    void registerClient() throws Exception {
        clientKey = newClient("Fintech A").apiKey();
    }

    @Test
    void opensAnAccountInBrl() throws Exception {
        HttpResponse<String> response = post("/v1/accounts", """
                {"holderName": "Maria Silva", "document": "529.982.247-25", "currency": "BRL"}
                """);

        assertThat(response.statusCode()).isEqualTo(201);
        String id = idFromLocation(response);
        assertThat(UUID.fromString(id).version()).isEqualTo(4);
        assertThat(response.body())
                .contains("\"id\":\"" + id + "\"")
                .contains("\"type\":\"CUSTOMER\"")
                .contains("\"currency\":\"BRL\"")
                .contains("\"holderName\":\"Maria Silva\"");
    }

    @Test
    void aNewAccountHasItsThreeBalancesAtZero() throws Exception {
        String id = openAccount();

        HttpResponse<String> response = get("/v1/accounts/" + id);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body())
                .contains("\"id\":\"" + id + "\"")
                .contains("\"currency\":\"BRL\"")
                .contains("\"ledgerBalance\":0")
                .contains("\"heldAmount\":0")
                .contains("\"availableBalance\":0");
    }

    @Test
    void anUnknownAccountIsNotFound() throws Exception {
        HttpResponse<String> response = get("/v1/accounts/" + UUID.randomUUID());

        assertThat(response.statusCode()).isEqualTo(404);
    }

    // Anything that is not a valid id answers exactly like an id that does not exist (threat T4).
    @Test
    void aMalformedIdAnswersExactlyLikeAnUnknownOne() throws Exception {
        HttpResponse<String> unknown = get("/v1/accounts/" + UUID.randomUUID());
        HttpResponse<String> malformed = get("/v1/accounts/not-a-uuid");

        assertThat(malformed.statusCode()).isEqualTo(404);
        assertThat(malformed.body()).isEqualTo(unknown.body());
    }

    // Threat T9: the document never comes back, neither in a response nor in an error.
    @Test
    void neverReturnsTheDocument() throws Exception {
        HttpResponse<String> opened = post("/v1/accounts", """
                {"holderName": "Maria Silva", "document": "%s", "currency": "BRL"}
                """.formatted(CPF));
        HttpResponse<String> read = get("/v1/accounts/" + idFromLocation(opened));
        HttpResponse<String> refused = post("/v1/accounts", """
                {"holderName": "Maria Silva", "document": "52998224724", "currency": "BRL"}
                """);

        assertThat(opened.body()).doesNotContain("529982247");
        assertThat(read.body()).doesNotContain("529982247");
        assertThat(refused.statusCode()).isEqualTo(400);
        assertThat(refused.body()).doesNotContain("529982247");
    }

    @Test
    void refusesAMissingHolderName() throws Exception {
        HttpResponse<String> response = post("/v1/accounts", """
                {"document": "%s", "currency": "BRL"}
                """.formatted(CPF));

        assertThat(response.statusCode()).isEqualTo(400);
    }

    @Test
    void refusesACurrencyOtherThanBrl() throws Exception {
        HttpResponse<String> response = post("/v1/accounts", """
                {"holderName": "Maria Silva", "document": "%s", "currency": "USD"}
                """.formatted(CPF));

        assertThat(response.statusCode()).isEqualTo(422);
    }

    @Test
    void refusesABodyThatIsNotJson() throws Exception {
        HttpResponse<String> response = post("/v1/accounts", "holderName=Maria");

        assertThat(response.statusCode()).isEqualTo(400);
    }

    @Test
    void theAccountBelongsToTheClientThatOpenedIt() throws Exception {
        String id = openAccount();
        String otherKey = newClient("Fintech B").apiKey();

        assertThat(get("/v1/accounts/" + id, clientKey).statusCode()).isEqualTo(200);
        assertThat(get("/v1/accounts/" + id, otherKey).statusCode()).isEqualTo(404);
    }

    // Threat T4: the answer for another client's account is the answer for an account that does not exist,
    // byte for byte, so it tells nobody which ids exist.
    @Test
    void anotherClientsAccountAnswersExactlyLikeAnUnknownOne() throws Exception {
        String id = openAccount();
        String otherKey = newClient("Fintech B").apiKey();

        HttpResponse<String> foreign = get("/v1/accounts/" + id, otherKey);
        HttpResponse<String> unknown = get("/v1/accounts/" + UUID.randomUUID(), otherKey);

        assertThat(foreign.statusCode()).isEqualTo(404);
        assertThat(unknown.statusCode()).isEqualTo(404);
        assertThat(foreign.body().getBytes(StandardCharsets.UTF_8))
                .isEqualTo(unknown.body().getBytes(StandardCharsets.UTF_8));
        assertThat(headersWithoutDate(foreign)).isEqualTo(headersWithoutDate(unknown));
    }

    @Test
    void theInternalAccountsAreNotFoundForAClient() throws Exception {
        String settlement = jdbc.sql("SELECT id::text FROM account WHERE holder_name = 'settlement'")
                .query(String.class).single();

        HttpResponse<String> internal = get("/v1/accounts/" + settlement, clientKey);
        HttpResponse<String> unknown = get("/v1/accounts/" + UUID.randomUUID(), clientKey);

        assertThat(internal.statusCode()).isEqualTo(404);
        assertThat(internal.body()).isEqualTo(unknown.body());
    }

    @Test
    void everyAccountRouteNeedsAValidApiKey() throws Exception {
        String id = openAccount();
        List<String> refusedKeys = new ArrayList<>();
        refusedKeys.add(null);
        refusedKeys.add("garbage");
        refusedKeys.add("plk_" + "A".repeat(43));

        HttpResponse<String> first = null;
        for (String key : refusedKeys) {
            for (HttpResponse<String> response : List.of(get("/v1/accounts/" + id, key),
                    get("/v1/accounts/not-a-uuid", key), post("/v1/accounts", MARIA, key))) {
                assertThat(response.statusCode()).isEqualTo(401);
                assertThat(response.headers().firstValue("WWW-Authenticate")).contains("Bearer");
                assertThat(response.body()).doesNotContain("Maria").doesNotContain(id);
                if (first == null) {
                    first = response;
                }
                assertThat(response.body()).isEqualTo(first.body());
            }
        }
    }

    @Test
    void aRevokedKeyFailsFromTheNextRequestOn() throws Exception {
        NewClient client = newClient("Fintech C");
        HttpResponse<String> opened = post("/v1/accounts", MARIA, client.apiKey());
        String account = idFromLocation(opened);
        HttpResponse<String> neverIssued = get("/v1/accounts/" + account, "plk_" + "A".repeat(43));

        HttpResponse<String> revoked = post(client.location() + "/revoke", "", adminKey());
        HttpResponse<String> read = get("/v1/accounts/" + account, client.apiKey());
        HttpResponse<String> open = post("/v1/accounts", MARIA, client.apiKey());

        assertThat(revoked.statusCode()).isEqualTo(204);
        assertThat(read.statusCode()).isEqualTo(401);
        assertThat(open.statusCode()).isEqualTo(401);
        // A revoked key gets the generic answer of a key that never existed.
        assertThat(read.body()).isEqualTo(neverIssued.body());
    }

    // PRD #3, story 60: the administrator registers clients and never holds nor reads money.
    @Test
    void theAdministratorCanNeitherReadNorOpenAccounts() throws Exception {
        String id = openAccount();

        HttpResponse<String> read = get("/v1/accounts/" + id, adminKey());
        HttpResponse<String> open = post("/v1/accounts", MARIA, adminKey());

        assertThat(read.statusCode()).isEqualTo(403);
        assertThat(read.body()).doesNotContain("Maria").doesNotContain("ledgerBalance");
        assertThat(open.statusCode()).isEqualTo(403);
        assertThat(jdbc.sql("SELECT count(*) FROM account a JOIN client c ON c.id = a.owner_client_id "
                + "WHERE c.role = 'ADMIN'").query(Long.class).single()).isZero();
    }

    private record NewClient(String apiKey, String location) {
    }

    private NewClient newClient(String name) throws Exception {
        HttpResponse<String> registered = post("/v1/admin/clients", "{\"name\": \"%s\"}".formatted(name), adminKey());
        assertThat(registered.statusCode()).isEqualTo(201);
        return new NewClient(AdminBootstrap.apiKeyIn(registered),
                registered.headers().firstValue("Location").orElseThrow());
    }

    private String adminKey() throws Exception {
        return AdminBootstrap.adminApiKey(port);
    }

    private static Map<String, List<String>> headersWithoutDate(HttpResponse<String> response) {
        Map<String, List<String>> headers = new TreeMap<>(response.headers().map());
        headers.remove("date");
        return headers;
    }

    private String openAccount() throws IOException, InterruptedException {
        HttpResponse<String> response = post("/v1/accounts", """
                {"holderName": "Maria Silva", "document": "%s", "currency": "BRL"}
                """.formatted(CPF));
        assertThat(response.statusCode()).isEqualTo(201);
        return idFromLocation(response);
    }

    private static String idFromLocation(HttpResponse<String> response) {
        String location = response.headers().firstValue("Location").orElseThrow();
        assertThat(location).startsWith("/v1/accounts/");
        return location.substring("/v1/accounts/".length());
    }

    private HttpResponse<String> post(String path, String json) throws IOException, InterruptedException {
        return post(path, json, clientKey);
    }

    private HttpResponse<String> post(String path, String json, String bearer) throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(uri(path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json));
        return http.send(withBearer(request, bearer).build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String path) throws IOException, InterruptedException {
        return get(path, clientKey);
    }

    private HttpResponse<String> get(String path, String bearer) throws IOException, InterruptedException {
        return http.send(withBearer(HttpRequest.newBuilder(uri(path)).GET(), bearer).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private static HttpRequest.Builder withBearer(HttpRequest.Builder request, String bearer) {
        return bearer == null ? request : request.header("Authorization", "Bearer " + bearer);
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }
}
