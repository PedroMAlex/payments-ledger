package io.github.pedromalex.ledger.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.pedromalex.ledger.support.IntegrationTest;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;

/** Opening an account and reading its balances through the HTTP API (PRD #3, stories 1 to 3; seam 1). */
class AccountApiIT extends IntegrationTest {

    private static final String CPF = "52998224725";

    private final HttpClient http = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;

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
        return http.send(HttpRequest.newBuilder(uri(path))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(json))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String path) throws IOException, InterruptedException {
        return http.send(HttpRequest.newBuilder(uri(path)).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }
}
