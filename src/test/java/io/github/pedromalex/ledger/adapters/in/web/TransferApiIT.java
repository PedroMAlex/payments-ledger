package io.github.pedromalex.ledger.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.pedromalex.ledger.support.AdminBootstrap;
import io.github.pedromalex.ledger.support.EndToEndIds;
import io.github.pedromalex.ledger.support.IntegrationTest;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Duration;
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
 * Internal transfers through the API (issue #17; ADR-0003; threats T1, T4 and T6; seam 2), each with an
 * Idempotency-Key (issue #18; ADR-0004; threat T2).
 */
class TransferApiIT extends IntegrationTest {

    private static final int PARALLEL = 12;
    private static final Pattern LEDGER_BALANCE = Pattern.compile("\"ledgerBalance\":(-?\\d+)");

    private final HttpClient http = HttpClient.newHttpClient();

    @Autowired
    private JdbcClient jdbc;

    @LocalServerPort
    private int port;

    private String ownerKey;
    private String otherKey;
    private String source;
    private String destination;

    @BeforeEach
    void openAccounts() throws Exception {
        ownerKey = registerClient("Fintech A");
        otherKey = registerClient("Fintech B");
        source = openAccount(ownerKey, "Maria Silva");
        destination = openAccount(otherKey, "João Souza");
    }

    @Test
    void aTransferMovesMoneyAndTheOwnerOfTheSourceReadsIt() throws Exception {
        deposit(source, 1_000);

        HttpResponse<String> made = transfer(ownerKey, source, destination, 300);

        assertThat(made.statusCode()).isEqualTo(201);
        String location = made.headers().firstValue("Location").orElseThrow();
        assertThat(made.body())
                .contains("\"sourceAccountId\":\"" + source + "\"")
                .contains("\"destinationAccountId\":\"" + destination + "\"")
                .contains("\"amount\":300")
                .contains("\"currency\":\"BRL\"");
        assertThat(ledgerBalance(ownerKey, source)).isEqualTo(700);
        assertThat(ledgerBalance(otherKey, destination)).isEqualTo(300);
        assertThat(globalSum()).isZero();

        HttpResponse<String> read = get(location, ownerKey);
        assertThat(read.statusCode()).isEqualTo(200);
        assertThat(read.body()).isEqualTo(made.body());
    }

    // Threat T1: a refused transfer leaves no posting behind.
    @Test
    void aTransferAboveTheBalanceIsRefusedWithoutPostingAnything() throws Exception {
        deposit(source, 1_000);
        long postingsBefore = postingCount();

        HttpResponse<String> refused = transfer(ownerKey, source, destination, 1_001);

        assertThat(refused.statusCode()).isEqualTo(422);
        assertThat(postingCount()).isEqualTo(postingsBefore);
        assertThat(ledgerBalance(ownerKey, source)).isEqualTo(1_000);
        assertThat(ledgerBalance(otherKey, destination)).isZero();
    }

    @Test
    void aTransferToTheSourceAccountItselfIsRefused() throws Exception {
        deposit(source, 1_000);

        assertThat(transfer(ownerKey, source, source, 100).statusCode()).isEqualTo(422);
        assertThat(ledgerBalance(ownerKey, source)).isEqualTo(1_000);
    }

    // Threat T4: debiting another client's account answers exactly like an unknown or malformed id.
    @Test
    void aSourceAccountOfAnotherClientIsAnsweredLikeAnUnknownOne() throws Exception {
        deposit(destination, 1_000);

        HttpResponse<String> foreign = transfer(ownerKey, destination, source, 100);
        HttpResponse<String> unknown = transfer(ownerKey, UUID.randomUUID().toString(), source, 100);
        HttpResponse<String> malformed = transfer(ownerKey, "not-a-uuid", source, 100);

        assertThat(foreign.statusCode()).isEqualTo(404);
        assertThat(unknown.statusCode()).isEqualTo(404);
        assertThat(malformed.statusCode()).isEqualTo(404);
        assertThat(foreign.body()).isEqualTo(unknown.body()).isEqualTo(malformed.body());
        assertThat(ledgerBalance(otherKey, destination)).isEqualTo(1_000);
    }

    @Test
    void anUnknownOrInternalDestinationIsRefused() throws Exception {
        deposit(source, 1_000);
        String settlement = jdbc.sql("SELECT id::text FROM account WHERE holder_name = 'settlement'")
                .query(String.class).single();

        assertThat(transfer(ownerKey, source, UUID.randomUUID().toString(), 100).statusCode()).isEqualTo(422);
        assertThat(transfer(ownerKey, source, "not-a-uuid", 100).statusCode()).isEqualTo(422);
        assertThat(transfer(ownerKey, source, settlement, 100).statusCode()).isEqualTo(422);
        assertThat(ledgerBalance(ownerKey, source)).isEqualTo(1_000);
    }

    @Test
    void refusesMissingOrInvalidAmounts() throws Exception {
        deposit(source, 1_000);
        HttpResponse<String> missing = post("/v1/transfers", ownerKey, UUID.randomUUID().toString(), """
                {"sourceAccountId": "%s", "destinationAccountId": "%s", "currency": "BRL"}
                """.formatted(source, destination));

        assertThat(missing.statusCode()).isEqualTo(400);
        for (long amount : new long[] {0, -100, 100_000_001}) {
            assertThat(transfer(ownerKey, source, destination, amount).statusCode()).isEqualTo(422);
        }
        assertThat(ledgerBalance(ownerKey, source)).isEqualTo(1_000);
    }

    // Threat T4: only the owner of the source reads a transfer; the destination's owner gets a plain 404.
    @Test
    void anyoneButTheOwnerOfTheSourceIsToldTheTransferDoesNotExist() throws Exception {
        deposit(source, 1_000);
        String location = transfer(ownerKey, source, destination, 300).headers().firstValue("Location").orElseThrow();

        HttpResponse<String> byDestinationOwner = get(location, otherKey);
        HttpResponse<String> unknown = get("/v1/transfers/" + UUID.randomUUID(), ownerKey);
        HttpResponse<String> malformed = get("/v1/transfers/not-a-uuid", ownerKey);

        assertThat(byDestinationOwner.statusCode()).isEqualTo(404);
        assertThat(unknown.statusCode()).isEqualTo(404);
        assertThat(malformed.statusCode()).isEqualTo(404);
        assertThat(byDestinationOwner.body()).isEqualTo(unknown.body()).isEqualTo(malformed.body());
    }

    // Threat T1 and ADR-0003 item 6: parallel transfers from the same account never spend more than it has.
    @Test
    void parallelTransfersFromTheSameAccountNeverOverdrawIt() throws Exception {
        deposit(source, 1_000);

        List<HttpResponse<String>> responses = inParallel(i -> transfer(ownerKey, source, destination, 100));

        assertThat(responses).extracting(HttpResponse::statusCode).containsOnly(201, 422);
        assertThat(responses).filteredOn(response -> response.statusCode() == 201).hasSize(10);
        assertThat(ledgerBalance(ownerKey, source)).isZero();
        assertThat(ledgerBalance(otherKey, destination)).isEqualTo(1_000);
        assertThat(postedBalance(source)).isZero();
        assertThat(postedBalance(destination)).isEqualTo(1_000);
        assertThat(negativeCustomerBalances()).isZero();
        assertThat(globalSum()).isZero();
    }

    // ADR-0003 item 2: A→B and B→A at the same time lock in the same order, so they never deadlock.
    @Test
    void crossedTransfersInParallelFinishWithoutDeadlock() throws Exception {
        deposit(source, 10_000);
        deposit(destination, 10_000);

        List<HttpResponse<String>> responses = inParallel(i -> i % 2 == 0
                ? transfer(ownerKey, source, destination, 100 + i)
                : transfer(otherKey, destination, source, 100 + i));

        // Even indexes send 100, 102, … 110 one way (630); odd ones send 101, 103, … 111 the other (636).
        long expectedSource = 10_000 - 630 + 636;
        long expectedDestination = 10_000 - 636 + 630;
        assertThat(responses).extracting(HttpResponse::statusCode).containsOnly(201);
        assertThat(ledgerBalance(ownerKey, source)).isEqualTo(expectedSource);
        assertThat(ledgerBalance(otherKey, destination)).isEqualTo(expectedDestination);
        assertThat(postedBalance(source)).isEqualTo(expectedSource);
        assertThat(postedBalance(destination)).isEqualTo(expectedDestination);
        assertThat(negativeCustomerBalances()).isZero();
        assertThat(globalSum()).isZero();
    }

    // ADR-0004 item 1: without a valid key nothing moves, whatever the body says.
    @Test
    void aTransferWithoutAValidIdempotencyKeyIsRefused() throws Exception {
        deposit(source, 1_000);
        String body = transferBody(source, destination, 100);

        HttpResponse<String> missing = post("/v1/transfers", ownerKey, null, body);
        HttpResponse<String> blank = post("/v1/transfers", ownerKey, " ", body);
        HttpResponse<String> tooLong = post("/v1/transfers", ownerKey, "k".repeat(65), body);

        assertThat(missing.statusCode()).isEqualTo(400);
        assertThat(blank.statusCode()).isEqualTo(400);
        assertThat(tooLong.statusCode()).isEqualTo(400);
        assertThat(missing.body()).contains("Idempotency-Key").doesNotContain("k".repeat(65));
        assertThat(transfer(ownerKey, "k".repeat(64), source, destination, 100).statusCode()).isEqualTo(201);
        assertThat(ledgerBalance(ownerKey, source)).isEqualTo(900);
    }

    // Threat T2: a retry gets the first answer, status and Location included, and moves nothing again.
    @Test
    void aRepeatedTransferGetsTheRecordedAnswerAndMovesMoneyOnce() throws Exception {
        deposit(source, 1_000);
        String key = UUID.randomUUID().toString();

        HttpResponse<String> first = transfer(ownerKey, key, source, destination, 300);
        HttpResponse<String> repeated = transfer(ownerKey, key, source, destination, 300);

        assertThat(first.statusCode()).isEqualTo(201);
        assertThat(repeated.statusCode()).isEqualTo(201);
        assertThat(repeated.body()).isEqualTo(first.body());
        assertThat(repeated.headers().firstValue("Location")).isEqualTo(first.headers().firstValue("Location"));
        assertThat(repeated.headers().firstValue("Content-Type").orElseThrow()).startsWith("application/json");
        assertThat(ledgerBalance(ownerKey, source)).isEqualTo(700);
        assertThat(ledgerBalance(otherKey, destination)).isEqualTo(300);
    }

    // ADR-0004: the same key with another body is refused, and the first transfer stands alone.
    @Test
    void theSameKeyWithAnotherBodyIsRefused() throws Exception {
        deposit(source, 1_000);
        String key = UUID.randomUUID().toString();
        transfer(ownerKey, key, source, destination, 300);

        HttpResponse<String> reused = transfer(ownerKey, key, source, destination, 400);

        assertThat(reused.statusCode()).isEqualTo(422);
        assertThat(reused.body()).contains("Idempotency-Key");
        assertThat(ledgerBalance(ownerKey, source)).isEqualTo(700);
    }

    // ADR-0004: a failed request rolls its key back, so the client may repeat the same key later.
    @Test
    void aFailedTransferDoesNotKeepItsKey() throws Exception {
        String key = UUID.randomUUID().toString();

        HttpResponse<String> refused = transfer(ownerKey, key, source, destination, 300);
        deposit(source, 1_000);
        HttpResponse<String> retried = transfer(ownerKey, key, source, destination, 300);

        assertThat(refused.statusCode()).isEqualTo(422);
        assertThat(retried.statusCode()).isEqualTo(201);
        assertThat(ledgerBalance(ownerKey, source)).isEqualTo(700);
    }

    // The key is the client's own name: another client using the same one makes its own transfer.
    @Test
    void anotherClientMayUseTheSameKey() throws Exception {
        deposit(source, 1_000);
        deposit(destination, 1_000);
        String key = UUID.randomUUID().toString();

        assertThat(transfer(ownerKey, key, source, destination, 300).statusCode()).isEqualTo(201);
        assertThat(transfer(otherKey, key, destination, source, 100).statusCode()).isEqualTo(201);
        assertThat(ledgerBalance(ownerKey, source)).isEqualTo(800);
        assertThat(ledgerBalance(otherKey, destination)).isEqualTo(1_200);
    }

    // Threat T2 and ADR-0003 item 6: the same request sent many times at once debits once.
    @Test
    void theSameKeyInParallelDebitsOnce() throws Exception {
        deposit(source, 1_000);
        String key = UUID.randomUUID().toString();

        List<HttpResponse<String>> responses = inParallel(i -> transfer(ownerKey, key, source, destination, 100));

        assertThat(responses).extracting(HttpResponse::statusCode).containsOnly(201);
        assertThat(responses).extracting(HttpResponse::body).containsOnly(responses.getFirst().body());
        assertThat(ledgerBalance(ownerKey, source)).isEqualTo(900);
        assertThat(ledgerBalance(otherKey, destination)).isEqualTo(100);
        assertThat(postedBalance(source)).isEqualTo(900);
        assertThat(negativeCustomerBalances()).isZero();
        assertThat(globalSum()).isZero();
    }

    // ADR-0004: a duplicate waits at most 5 seconds for the first request, then is told to try again.
    @Test
    void aDuplicateThatWaitsTooLongForTheFirstRequestGetsAConflict() throws Exception {
        deposit(source, 1_000);
        String key = UUID.randomUUID().toString();
        String ownerId = jdbc.sql("SELECT owner_client_id::text FROM account WHERE id = :id")
                .param("id", UUID.fromString(source)).query(String.class).single();

        // Another request holds the key in a transaction that has not ended.
        try (Connection first = DriverManager.getConnection(POSTGRES.getJdbcUrl(), APP_ROLE, APP_PASSWORD)) {
            first.setAutoCommit(false);
            try (var statement = first.createStatement()) {
                statement.execute("INSERT INTO idempotency_key (client_id, idempotency_key, request_fingerprint, "
                        + "claimed_at) VALUES ('" + ownerId + "', '" + key + "', '\\x" + "00".repeat(32)
                        + "', now())");
            }
            long started = System.nanoTime();

            HttpResponse<String> duplicate = transfer(ownerKey, key, source, destination, 100);

            assertThat(duplicate.statusCode()).isEqualTo(409);
            assertThat(Duration.ofNanos(System.nanoTime() - started)).isGreaterThanOrEqualTo(Duration.ofSeconds(5));
            first.rollback();
        }
        assertThat(ledgerBalance(ownerKey, source)).isEqualTo(1_000);
        // Nothing was kept: once the first request is gone, the same key goes through.
        assertThat(transfer(ownerKey, key, source, destination, 100).statusCode()).isEqualTo(201);
    }

    private String registerClient(String name) throws Exception {
        return AdminBootstrap.apiKeyIn(post("/v1/admin/clients", AdminBootstrap.adminApiKey(port),
                "{\"name\": \"" + name + "\"}"));
    }

    private String openAccount(String key, String holderName) throws Exception {
        HttpResponse<String> opened = post("/v1/accounts", key, """
                {"holderName": "%s", "document": "52998224725", "currency": "BRL"}
                """.formatted(holderName));
        return opened.headers().firstValue("Location").orElseThrow().substring("/v1/accounts/".length());
    }

    private void deposit(String account, long amount) throws Exception {
        HttpResponse<String> deposited = post("/simulator/deposits", null, """
                {"endToEndId": "%s", "accountId": "%s", "amount": %d, "currency": "BRL"}
                """.formatted(EndToEndIds.random(), account, amount));
        assertThat(deposited.statusCode()).isEqualTo(200);
    }

    // A new Idempotency-Key per call: each call is a new request, not a retry.
    private HttpResponse<String> transfer(String key, String from, String to, long amount) throws Exception {
        return transfer(key, UUID.randomUUID().toString(), from, to, amount);
    }

    private HttpResponse<String> transfer(String key, String idempotencyKey, String from, String to, long amount)
            throws Exception {
        return post("/v1/transfers", key, idempotencyKey, transferBody(from, to, amount));
    }

    private static String transferBody(String from, String to, long amount) {
        return """
                {"sourceAccountId": "%s", "destinationAccountId": "%s", "amount": %d, "currency": "BRL"}
                """.formatted(from, to, amount);
    }

    private long ledgerBalance(String key, String account) throws Exception {
        HttpResponse<String> read = get("/v1/accounts/" + account, key);
        assertThat(read.statusCode()).isEqualTo(200);
        Matcher matcher = LEDGER_BALANCE.matcher(read.body());
        assertThat(matcher.find()).isTrue();
        return Long.parseLong(matcher.group(1));
    }

    // The truth behind the materialized balance (ADR-0001 item 5).
    private long postedBalance(String account) {
        return jdbc.sql("""
                        SELECT coalesce(sum(CASE direction WHEN 'CREDIT' THEN amount ELSE -amount END), 0)
                        FROM ledger_posting WHERE account_id = :id
                        """)
                .param("id", UUID.fromString(account)).query(Long.class).single();
    }

    private long postingCount() {
        return jdbc.sql("SELECT count(*) FROM ledger_posting").query(Long.class).single();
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

    private long globalSum() {
        return jdbc.sql("SELECT coalesce(sum(CASE direction WHEN 'CREDIT' THEN amount ELSE -amount END), 0) "
                + "FROM ledger_posting").query(Long.class).single();
    }

    private HttpResponse<String> get(String path, String bearer) throws Exception {
        return http.send(HttpRequest.newBuilder(uri(path)).header("Authorization", "Bearer " + bearer).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, String bearer, String json) throws Exception {
        return post(path, bearer, null, json);
    }

    private HttpResponse<String> post(String path, String bearer, String idempotencyKey, String json)
            throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(uri(path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json));
        if (bearer != null) {
            request.header("Authorization", "Bearer " + bearer);
        }
        if (idempotencyKey != null) {
            request.header("Idempotency-Key", idempotencyKey);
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
