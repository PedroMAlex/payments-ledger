package io.github.pedromalex.ledger;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.pedromalex.ledger.support.IntegrationTest;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.TestPropertySource;

/**
 * Smoke test through the HTTP API: the health endpoint answers UP only if the application reaches
 * PostgreSQL with its own role. It is the pattern for every API-level test (PRD seam 1).
 */
// Component details stay hidden in production; the test turns them on to see the database check.
@TestPropertySource(properties = "management.endpoint.health.show-components=always")
class HealthSmokeIT extends IntegrationTest {

    @LocalServerPort
    private int port;

    @Test
    void healthIsUpWithTheDatabaseReachable() throws Exception {
        HttpResponse<String> response = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/actuator/health")).GET().build(),
                HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body())
                .contains("\"status\":\"UP\"")
                .contains("\"db\":{\"status\":\"UP\"");
    }
}
