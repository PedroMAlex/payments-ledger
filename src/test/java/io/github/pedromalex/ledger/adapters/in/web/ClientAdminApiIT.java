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
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The first administrator from the bootstrap token, and clients registered with an API key shown once
 * (PRD #3, stories 57 and 58; threat T4; seam 1).
 *
 * <p>The first bootstrap of the run is a race of simultaneous calls ({@link AdminBootstrap}).
 */
class ClientAdminApiIT extends IntegrationTest {

    private final HttpClient http = HttpClient.newHttpClient();

    @Autowired
    private JdbcClient jdbc;

    @LocalServerPort
    private int port;

    @Test
    void ofManySimultaneousBootstrapsExactlyOneCreatesTheAdministrator() throws Exception {
        List<HttpResponse<String>> race = AdminBootstrap.race(port);

        List<HttpResponse<String>> created = race.stream().filter(r -> r.statusCode() == 201).toList();
        assertThat(created).hasSize(1);
        assertThat(race).filteredOn(r -> r.statusCode() != 201)
                .hasSize(AdminBootstrap.CONTENDERS - 1)
                .allSatisfy(refused -> {
                    assertThat(refused.statusCode()).isEqualTo(401);
                    assertThat(refused.body()).doesNotContain("apiKey");
                });
        assertThat(jdbc.sql("SELECT count(*) FROM client WHERE role = 'ADMIN'").query(Long.class).single())
                .isEqualTo(1);

        HttpResponse<String> winner = created.getFirst();
        assertThat(winner.body()).contains("\"role\":\"ADMIN\"");
        assertThat(apiKeyIn(winner)).startsWith("plk_");
        assertThat(winner.headers().firstValue("Cache-Control")).contains("no-store");
    }

    @Test
    void theBootstrapTokenDoesNotWorkASecondTime() throws Exception {
        AdminBootstrap.race(port);

        HttpResponse<String> again = post("/v1/admin/bootstrap", BOOTSTRAP_TOKEN, "");
        HttpResponse<String> wrong = post("/v1/admin/bootstrap", "x".repeat(BOOTSTRAP_TOKEN.length()), "");

        assertThat(again.statusCode()).isEqualTo(401);
        assertThat(again.body()).doesNotContain("apiKey");
        // A spent token answers exactly like a wrong one.
        assertThat(again.body()).isEqualTo(wrong.body());
        assertThat(jdbc.sql("SELECT count(*) FROM client WHERE role = 'ADMIN'").query(Long.class).single())
                .isEqualTo(1);
    }

    @Test
    void aBootstrapWithoutTokenIsRefused() throws Exception {
        HttpResponse<String> response = post("/v1/admin/bootstrap", null, "");

        assertThat(response.statusCode()).isEqualTo(401);
    }

    @Test
    void theAdministratorRegistersAClientAndReceivesItsKeyOnce() throws Exception {
        HttpResponse<String> response = registerClient("Fintech Exemplo");

        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(response.body())
                .contains("\"name\":\"Fintech Exemplo\"")
                .contains("\"role\":\"CLIENT\"");
        assertThat(apiKeyIn(response)).startsWith("plk_");
        assertThat(response.headers().firstValue("Location").orElseThrow()).startsWith("/v1/admin/clients/");
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
    }

    @Test
    void theKeyNeverAppearsAgain() throws Exception {
        HttpResponse<String> registered = registerClient("Fintech Exemplo");
        String key = apiKeyIn(registered);
        String location = registered.headers().firstValue("Location").orElseThrow();

        HttpResponse<String> read = get(location, adminKey());

        assertThat(read.statusCode()).isEqualTo(200);
        assertThat(read.body()).contains("\"name\":\"Fintech Exemplo\"").doesNotContain(key).doesNotContain("apiKey");
    }

    // Only the SHA-256 is stored: nothing in the client table holds the key in clear.
    @Test
    void storesOnlyTheSha256OfTheKey() throws Exception {
        HttpResponse<String> registered = registerClient("Fintech Exemplo");
        String key = apiKeyIn(registered);
        UUID id = UUID.fromString(registered.headers().firstValue("Location").orElseThrow()
                .substring("/v1/admin/clients/".length()));

        String storedRow = jdbc.sql("SELECT row_to_json(c)::text FROM client c WHERE id = :id")
                .param("id", id).query(String.class).single();
        String storedHash = jdbc.sql("SELECT api_key_hash FROM client WHERE id = :id")
                .param("id", id).query(String.class).single();

        assertThat(storedRow).doesNotContain(key).doesNotContain(key.substring(4));
        assertThat(storedHash).isEqualTo(sha256Hex(key));
    }

    @Test
    void registeringAClientNeedsAnApiKey() throws Exception {
        HttpResponse<String> missing = post("/v1/admin/clients", null, "{\"name\": \"Fintech\"}");
        HttpResponse<String> neverIssued = post("/v1/admin/clients",
                "plk_" + "A".repeat(43), "{\"name\": \"Fintech\"}");
        HttpResponse<String> malformed = post("/v1/admin/clients", "garbage", "{\"name\": \"Fintech\"}");

        for (HttpResponse<String> response : List.of(missing, neverIssued, malformed)) {
            assertThat(response.statusCode()).isEqualTo(401);
            assertThat(response.headers().firstValue("WWW-Authenticate")).contains("Bearer");
            assertThat(response.body()).isEqualTo(missing.body());
        }
    }

    // A client's key authenticates (403, not 401), but administration is not for clients.
    @Test
    void aClientKeyCannotAdministerClients() throws Exception {
        String clientKey = apiKeyIn(registerClient("Fintech A"));
        String location = registerClient("Fintech B").headers().firstValue("Location").orElseThrow();

        HttpResponse<String> register = post("/v1/admin/clients", clientKey, "{\"name\": \"Fintech C\"}");
        HttpResponse<String> read = get(location, clientKey);

        assertThat(register.statusCode()).isEqualTo(403);
        assertThat(read.statusCode()).isEqualTo(403);
    }

    // The bootstrap token is not an API key: it creates the administrator and nothing else.
    @Test
    void theBootstrapTokenIsNotAnApiKey() throws Exception {
        HttpResponse<String> response = post("/v1/admin/clients", BOOTSTRAP_TOKEN, "{\"name\": \"Fintech\"}");

        assertThat(response.statusCode()).isEqualTo(401);
    }

    @Test
    void refusesABlankName() throws Exception {
        HttpResponse<String> response = post("/v1/admin/clients", adminKey(), "{\"name\": \"  \"}");

        assertThat(response.statusCode()).isEqualTo(400);
    }

    @Test
    void anUnknownClientIsNotFound() throws Exception {
        HttpResponse<String> unknown = get("/v1/admin/clients/" + UUID.randomUUID(), adminKey());
        HttpResponse<String> malformed = get("/v1/admin/clients/not-a-uuid", adminKey());

        assertThat(unknown.statusCode()).isEqualTo(404);
        assertThat(malformed.statusCode()).isEqualTo(404);
        assertThat(malformed.body()).isEqualTo(unknown.body());
    }

    @Test
    void theAdministratorRevokesAClientsKey() throws Exception {
        HttpResponse<String> registered = registerClient("Fintech Revogada");
        String location = registered.headers().firstValue("Location").orElseThrow();
        assertThat(get(location, adminKey()).body()).contains("\"revokedAt\":null");

        HttpResponse<String> revoked = post(location + "/revoke", adminKey(), "");
        HttpResponse<String> again = post(location + "/revoke", adminKey(), "");

        assertThat(revoked.statusCode()).isEqualTo(204);
        assertThat(again.statusCode()).isEqualTo(204);
        assertThat(get(location, adminKey()).body()).containsPattern("\"revokedAt\":\"\\d{4}-");
        assertThat(post("/v1/admin/clients", apiKeyIn(registered), "{\"name\": \"x\"}").statusCode()).isEqualTo(401);
    }

    @Test
    void aClientCannotRevokeAnotherClientsKey() throws Exception {
        String clientKey = apiKeyIn(registerClient("Fintech A"));
        HttpResponse<String> victim = registerClient("Fintech B");
        String location = victim.headers().firstValue("Location").orElseThrow();

        HttpResponse<String> response = post(location + "/revoke", clientKey, "");

        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(get(location, adminKey()).body()).contains("\"revokedAt\":null");
    }

    @Test
    void revokingAnUnknownClientIsNotFound() throws Exception {
        HttpResponse<String> unknown = post("/v1/admin/clients/" + UUID.randomUUID() + "/revoke", adminKey(), "");
        HttpResponse<String> malformed = post("/v1/admin/clients/not-a-uuid/revoke", adminKey(), "");

        assertThat(unknown.statusCode()).isEqualTo(404);
        assertThat(malformed.body()).isEqualTo(unknown.body());
    }

    // The bootstrap token works once, so a revoked administrator key could never be replaced.
    @Test
    void theAdministratorKeyCannotBeRevoked() throws Exception {
        UUID adminId = jdbc.sql("SELECT id FROM client WHERE role = 'ADMIN'").query(UUID.class).single();

        HttpResponse<String> response = post("/v1/admin/clients/" + adminId + "/revoke", adminKey(), "");

        assertThat(response.statusCode()).isEqualTo(409);
        assertThat(get("/v1/admin/clients/" + adminId, adminKey()).statusCode()).isEqualTo(200);
    }

    private HttpResponse<String> registerClient(String name) throws Exception {
        return post("/v1/admin/clients", adminKey(), "{\"name\": \"%s\"}".formatted(name));
    }

    private String adminKey() throws Exception {
        return AdminBootstrap.adminApiKey(port);
    }

    private static String apiKeyIn(HttpResponse<String> response) {
        return AdminBootstrap.apiKeyIn(response);
    }

    private static String sha256Hex(String text) throws Exception {
        return HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
    }

    private HttpResponse<String> post(String path, String bearer, String json) throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(uri(path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json));
        if (bearer != null) {
            request.header("Authorization", "Bearer " + bearer);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String path, String bearer) throws IOException, InterruptedException {
        return http.send(HttpRequest.newBuilder(uri(path)).header("Authorization", "Bearer " + bearer).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }
}
