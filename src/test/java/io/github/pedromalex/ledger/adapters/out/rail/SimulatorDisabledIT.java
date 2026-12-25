package io.github.pedromalex.ledger.adapters.out.rail;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.pedromalex.ledger.support.EndToEndIds;
import io.github.pedromalex.ledger.support.IntegrationTest;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.TestPropertySource;

/** The simulator creates money without a credential, so turning it off must remove its route entirely. */
@TestPropertySource(properties = "ledger.rail.simulator.enabled=false")
class SimulatorDisabledIT extends IntegrationTest {

    @LocalServerPort
    private int port;

    @Test
    void withTheSimulatorOffTheDepositRouteDoesNotExist() throws Exception {
        HttpResponse<String> response = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/simulator/deposits"))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString("""
                                {"endToEndId": "%s", "accountId": "%s", "amount": 1000, "currency": "BRL"}
                                """.formatted(EndToEndIds.random(), UUID.randomUUID())))
                        .build(),
                HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(404);
    }
}
