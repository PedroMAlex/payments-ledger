package io.github.pedromalex.ledger.adapters.out.rail;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.pedromalex.ledger.support.AdminBootstrap;
import io.github.pedromalex.ledger.support.EndToEndIds;
import io.github.pedromalex.ledger.support.IntegrationTest;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Money arriving as a Pix from another bank, through the simulated rail's route, as seen from the ledger's
 * own API (issue #16; ADR-0001; threat T2; seam 1).
 */
class SimulatedDepositApiIT extends IntegrationTest {

    private static final int PARALLEL = 12;
    private static final Pattern LEDGER_BALANCE = Pattern.compile("\"ledgerBalance\":(-?\\d+)");

    private final HttpClient http = HttpClient.newHttpClient();

    @Autowired
    private JdbcClient jdbc;

    @LocalServerPort
    private int port;

    private String clientKey;
    private String account;

    @BeforeEach
    void openAccount() throws Exception {
        HttpResponse<String> registered = send("/v1/admin/clients", AdminBootstrap.adminApiKey(port),
                "{\"name\": \"Fintech A\"}");
        clientKey = AdminBootstrap.apiKeyIn(registered);
        HttpResponse<String> opened = send("/v1/accounts", clientKey, """
                {"holderName": "Maria Silva", "document": "52998224725", "currency": "BRL"}
                """);
        account = opened.headers().firstValue("Location").orElseThrow().substring("/v1/accounts/".length());
    }

    @Test
    void aDepositRaisesTheBalanceAndTheLedgerStillSumsToZero() throws Exception {
        String endToEndId = EndToEndIds.random();

        HttpResponse<String> deposit = deposit(endToEndId, account, 1_050);

        assertThat(deposit.statusCode()).isEqualTo(200);
        assertThat(deposit.body())
                .contains("\"endToEndId\":\"" + endToEndId + "\"")
                .contains("\"accountId\":\"" + account + "\"")
                .contains("\"amount\":1050");
        assertThat(ledgerBalance()).isEqualTo(1_050);
        assertThat(postedBalanceOfAccount()).isEqualTo(1_050);
        assertThat(globalSum()).isZero();
    }

    // Threat T2: a second notification of the same transfer answers the same and credits nothing more.
    @Test
    void theSameEndToEndIdIsCreditedOnce() throws Exception {
        String endToEndId = EndToEndIds.random();

        HttpResponse<String> first = deposit(endToEndId, account, 1_050);
        HttpResponse<String> again = deposit(endToEndId, account, 1_050);

        assertThat(again.statusCode()).isEqualTo(200);
        assertThat(again.body()).isEqualTo(first.body());
        assertThat(ledgerBalance()).isEqualTo(1_050);
        assertThat(jdbc.sql("SELECT count(*) FROM ledger_transaction WHERE reference = :id")
                .param("id", endToEndId).query(Long.class).single()).isEqualTo(1);
    }

    // ADR-0003 item 6: the same notification many times at once still credits once.
    @Test
    void theSameEndToEndIdNotifiedInParallelIsCreditedOnce() throws Exception {
        String endToEndId = EndToEndIds.random();

        List<HttpResponse<String>> responses = inParallel(i -> deposit(endToEndId, account, 700));

        assertThat(responses).allSatisfy(response -> assertThat(response.statusCode()).isEqualTo(200));
        assertThat(responses).extracting(HttpResponse::body).containsOnly(responses.getFirst().body());
        assertThat(ledgerBalance()).isEqualTo(700);
        assertThat(postedBalanceOfAccount()).isEqualTo(700);
        assertThat(globalSum()).isZero();
    }

    // ADR-0003 item 6: different transfers to the same account at once all land, and none is lost.
    @Test
    void manyDepositsInParallelToTheSameAccountAllLand() throws Exception {
        List<HttpResponse<String>> responses = inParallel(i -> deposit(EndToEndIds.random(), account, 100 + i));

        long expected = 0;
        for (int i = 0; i < PARALLEL; i++) {
            expected += 100 + i;
        }
        assertThat(responses).allSatisfy(response -> assertThat(response.statusCode()).isEqualTo(200));
        assertThat(ledgerBalance()).isEqualTo(expected);
        assertThat(postedBalanceOfAccount()).isEqualTo(expected);
        assertThat(negativeCustomerBalances()).isZero();
        assertThat(globalSum()).isZero();
    }

    // The rail's book names one transfer per endToEndId.
    @Test
    void anEndToEndIdAlreadyUsedForAnotherTransferIsRefused() throws Exception {
        String endToEndId = EndToEndIds.random();
        deposit(endToEndId, account, 1_050);

        HttpResponse<String> other = deposit(endToEndId, account, 9_999);

        assertThat(other.statusCode()).isEqualTo(409);
        assertThat(ledgerBalance()).isEqualTo(1_050);
    }

    // Threat T3: invalid amounts are refused without a single posting.
    @Test
    void refusesInvalidAmountsWithoutPostingAnything() throws Exception {
        for (long amount : new long[] {0, -100, 100_000_001}) {
            HttpResponse<String> refused = deposit(EndToEndIds.random(), account, amount);

            assertThat(refused.statusCode()).isEqualTo(422);
        }
        assertThat(ledgerBalance()).isZero();
        assertThat(postedBalanceOfAccount()).isZero();
    }

    // A transfer the ledger refused goes back to the sender, so its endToEndId does not stay taken.
    @Test
    void aRefusedTransferCanBeSentAgainCorrected() throws Exception {
        String endToEndId = EndToEndIds.random();

        HttpResponse<String> refused = deposit(endToEndId, account, 100_000_001);
        HttpResponse<String> corrected = deposit(endToEndId, account, 1_000);

        assertThat(refused.statusCode()).isEqualTo(422);
        assertThat(corrected.statusCode()).isEqualTo(200);
        assertThat(ledgerBalance()).isEqualTo(1_000);
    }

    @Test
    void refusesADepositToAnAccountThatIsNotACustomerAccount() throws Exception {
        String settlement = jdbc.sql("SELECT id::text FROM account WHERE holder_name = 'settlement'")
                .query(String.class).single();

        assertThat(deposit(EndToEndIds.random(), UUID.randomUUID().toString(), 1_000).statusCode()).isEqualTo(422);
        assertThat(deposit(EndToEndIds.random(), "not-a-uuid", 1_000).statusCode()).isEqualTo(422);
        assertThat(deposit(EndToEndIds.random(), settlement, 1_000).statusCode()).isEqualTo(422);
    }

    @Test
    void refusesAMalformedEndToEndId() throws Exception {
        HttpResponse<String> refused = deposit("not-an-end-to-end-id", account, 1_000);

        assertThat(refused.statusCode()).isEqualTo(400);
        assertThat(refused.body()).doesNotContain("not-an-end-to-end-id");
    }

    private long ledgerBalance() throws Exception {
        HttpResponse<String> read = http.send(HttpRequest.newBuilder(uri("/v1/accounts/" + account))
                .header("Authorization", "Bearer " + clientKey).GET().build(), HttpResponse.BodyHandlers.ofString());
        assertThat(read.statusCode()).isEqualTo(200);
        Matcher matcher = LEDGER_BALANCE.matcher(read.body());
        assertThat(matcher.find()).isTrue();
        return Long.parseLong(matcher.group(1));
    }

    // The truth behind the materialized balance (ADR-0001 item 5).
    private long postedBalanceOfAccount() {
        return jdbc.sql("""
                        SELECT coalesce(sum(CASE direction WHEN 'CREDIT' THEN amount ELSE -amount END), 0)
                        FROM ledger_posting WHERE account_id = :id
                        """)
                .param("id", UUID.fromString(account)).query(Long.class).single();
    }

    private long globalSum() {
        return jdbc.sql("SELECT coalesce(sum(CASE direction WHEN 'CREDIT' THEN amount ELSE -amount END), 0) "
                + "FROM ledger_posting").query(Long.class).single();
    }

    private long negativeCustomerBalances() {
        return jdbc.sql("SELECT count(*) FROM account_balance WHERE ledger_balance - held_amount < 0")
                .query(Long.class).single();
    }

    private List<HttpResponse<String>> inParallel(IndexedCall call) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(PARALLEL)) {
            List<Future<HttpResponse<String>>> calls = new ArrayList<>();
            for (int i = 0; i < PARALLEL; i++) {
                int index = i;
                Callable<HttpResponse<String>> task = () -> {
                    start.await();
                    return call.run(index);
                };
                calls.add(pool.submit(task));
            }
            start.countDown();
            List<HttpResponse<String>> responses = new ArrayList<>();
            for (Future<HttpResponse<String>> future : calls) {
                responses.add(future.get());
            }
            return responses;
        }
    }

    private HttpResponse<String> deposit(String endToEndId, String accountId, long amount) throws Exception {
        return send("/simulator/deposits", null, """
                {"endToEndId": "%s", "accountId": "%s", "amount": %d, "currency": "BRL"}
                """.formatted(endToEndId, accountId, amount));
    }

    private HttpResponse<String> send(String path, String bearer, String json) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(uri(path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json));
        if (bearer != null) {
            request.header("Authorization", "Bearer " + bearer);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    @FunctionalInterface
    private interface IndexedCall {
        HttpResponse<String> run(int index) throws Exception;
    }
}
