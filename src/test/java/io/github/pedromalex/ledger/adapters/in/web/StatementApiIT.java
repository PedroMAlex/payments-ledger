package io.github.pedromalex.ledger.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.pedromalex.ledger.support.AdminBootstrap;
import io.github.pedromalex.ledger.support.EndToEndIds;
import io.github.pedromalex.ledger.support.IntegrationTest;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The statement of an account through the API (issue #19; ADR-0001; threat T4). */
class StatementApiIT extends IntegrationTest {

    private final HttpClient http = HttpClient.newHttpClient();
    private final JsonMapper json = JsonMapper.builder().build();

    @LocalServerPort
    private int port;

    private String ownerKey;
    private String otherKey;
    private String account;
    private String otherAccount;

    @BeforeEach
    void openAccounts() throws Exception {
        ownerKey = registerClient("Fintech A");
        otherKey = registerClient("Fintech B");
        account = openAccount(ownerKey, "Maria Silva");
        otherAccount = openAccount(otherKey, "João Souza");
    }

    @Test
    void eachItemShowsItsLedgerTransactionAndTheBalanceAfterIt() throws Exception {
        deposit(account, 1_000);
        String transferId = transfer(ownerKey, account, otherAccount, 300);

        JsonNode statement = statement(ownerKey, account, "");

        assertThat(statement.get("accountId").asString()).isEqualTo(account);
        assertThat(statement.get("currency").asString()).isEqualTo("BRL");
        assertThat(statement.get("nextCursor").isNull()).isTrue();
        JsonNode items = statement.get("items");
        assertThat(items).hasSize(2);
        assertItem(items.get(0), "DEPOSIT", "CREDIT", 1_000, 1_000);
        assertItem(items.get(1), "INTERNAL_TRANSFER", "DEBIT", 300, 700);
        assertThat(items.get(1).get("transactionId").asString()).isEqualTo(transferId);
        assertThat(items.get(0).get("createdAt").asString()).matches("\\d{4}-\\d{2}-\\d{2}T.*Z");
    }

    // Issue #19: paging through with a small page, the items add up to the ledger balance.
    @Test
    void thePagesNeitherRepeatNorSkipAndTheirItemsAddUpToTheLedgerBalance() throws Exception {
        deposit(account, 1_000);
        deposit(otherAccount, 1_000);
        for (int i = 1; i <= 3; i++) {
            transfer(ownerKey, account, otherAccount, 100 * i);
            transfer(otherKey, otherAccount, account, 10 * i);
        }

        List<JsonNode> items = allItems(ownerKey, account, 2);

        long sum = 0;
        for (JsonNode item : items) {
            long amount = item.get("amount").asLong();
            sum += "CREDIT".equals(item.get("direction").asString()) ? amount : -amount;
            assertThat(item.get("balanceAfter").asLong()).isEqualTo(sum);
        }
        assertThat(items).hasSize(7);
        assertThat(items).extracting(item -> item.get("transactionId").asString()).doesNotHaveDuplicates();
        assertThat(sum).isEqualTo(ledgerBalance(ownerKey, account)).isEqualTo(1_000 - 600 + 60);
    }

    // The period picks the items by their date; the balance still counts what came before.
    @Test
    void aPeriodShowsOnlyThePostingsRecordedInIt() throws Exception {
        deposit(account, 1_000);
        transfer(ownerKey, account, otherAccount, 300);
        transfer(ownerKey, account, otherAccount, 200);
        JsonNode all = statement(ownerKey, account, "").get("items");
        String second = all.get(1).get("createdAt").asString();
        String third = all.get(2).get("createdAt").asString();

        JsonNode fromSecond = statement(ownerKey, account, "?from=" + encode(second)).get("items");
        JsonNode untilSecond = statement(ownerKey, account, "?to=" + encode(second)).get("items");
        JsonNode onlySecond = statement(ownerKey, account,
                "?from=" + encode(second) + "&to=" + encode(third)).get("items");

        assertThat(fromSecond).hasSize(2);
        assertThat(untilSecond).hasSize(1);
        assertThat(onlySecond).hasSize(1);
        assertItem(onlySecond.get(0), "INTERNAL_TRANSFER", "DEBIT", 300, 700);
    }

    // The date is when a transaction started, not when it committed: a posting dated before the period can sit
    // between two postings inside it. It is not listed, but it still counts in the balances after it.
    @Test
    void aPostingDatedBeforeThePeriodButRecordedInsideItStillCountsInTheBalances() throws Exception {
        deposit(account, 1_000);
        try (Connection late = DriverManager.getConnection(POSTGRES.getJdbcUrl(), APP_ROLE, APP_PASSWORD)) {
            late.setAutoCommit(false);
            // Fixes this transaction's date now, before the transfer below starts.
            execute(late, "SELECT now()");

            transfer(ownerKey, account, otherAccount, 300);
            creditLate(late, account, 50);
            late.commit();
        }
        transfer(ownerKey, account, otherAccount, 200);
        JsonNode all = statement(ownerKey, account, "").get("items");
        String firstTransfer = all.get(1).get("createdAt").asString();

        JsonNode period = statement(ownerKey, account, "?from=" + encode(firstTransfer)).get("items");

        assertThat(period).hasSize(2);
        assertItem(period.get(0), "INTERNAL_TRANSFER", "DEBIT", 300, 700);
        assertItem(period.get(1), "INTERNAL_TRANSFER", "DEBIT", 200, 550);
        assertThat(ledgerBalance(ownerKey, account)).isEqualTo(550);
    }

    // Threat T4: another client's account answers exactly like an unknown or malformed id.
    @Test
    void onlyTheOwnerReadsTheStatement() throws Exception {
        deposit(account, 1_000);

        HttpResponse<String> foreign = get("/v1/accounts/" + account + "/statement", otherKey);
        HttpResponse<String> unknown = get("/v1/accounts/" + UUID.randomUUID() + "/statement", otherKey);
        HttpResponse<String> malformed = get("/v1/accounts/not-a-uuid/statement", otherKey);

        assertThat(foreign.statusCode()).isEqualTo(404);
        assertThat(unknown.statusCode()).isEqualTo(404);
        assertThat(malformed.statusCode()).isEqualTo(404);
        assertThat(foreign.body()).isEqualTo(unknown.body()).isEqualTo(malformed.body());
    }

    @Test
    void refusesInvalidParameters() throws Exception {
        String path = "/v1/accounts/" + account + "/statement";

        assertThat(get(path + "?cursor=not-a-cursor", ownerKey).statusCode()).isEqualTo(400);
        assertThat(get(path + "?limit=0", ownerKey).statusCode()).isEqualTo(400);
        assertThat(get(path + "?limit=201", ownerKey).statusCode()).isEqualTo(400);
        assertThat(get(path + "?limit=abc", ownerKey).statusCode()).isEqualTo(400);
        assertThat(get(path + "?from=yesterday", ownerKey).statusCode()).isEqualTo(400);
        assertThat(get(path + "?from=2026-12-02T00:00:00Z&to=2026-12-01T00:00:00Z", ownerKey).statusCode())
                .isEqualTo(400);
    }

    // A deposit-shaped credit, written the way CreditDeposit writes one: postings, then the locked balance.
    private static void creditLate(Connection connection, String accountId, long amount) throws SQLException {
        String settlement;
        try (var statement = connection.createStatement();
             ResultSet row = statement.executeQuery("SELECT id FROM account WHERE holder_name = 'settlement'")) {
            row.next();
            settlement = row.getString(1);
        }
        UUID transaction = UUID.randomUUID();
        execute(connection, "SELECT ledger_balance FROM account_balance WHERE account_id = '" + accountId
                + "' FOR UPDATE");
        execute(connection, "INSERT INTO ledger_transaction (id, type, posting_count) VALUES ('" + transaction
                + "', 'DEPOSIT', 2)");
        execute(connection, "INSERT INTO ledger_posting (transaction_id, account_id, direction, amount, currency) "
                + "VALUES ('" + transaction + "', '" + settlement + "', 'DEBIT', " + amount + ", 'BRL'), ('"
                + transaction + "', '" + accountId + "', 'CREDIT', " + amount + ", 'BRL')");
        execute(connection, "UPDATE account_balance SET ledger_balance = ledger_balance + " + amount
                + " WHERE account_id = '" + accountId + "'");
    }

    private static void execute(Connection connection, String sql) throws SQLException {
        try (var statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private static void assertItem(JsonNode item, String type, String direction, long amount, long balanceAfter) {
        assertThat(item.get("type").asString()).isEqualTo(type);
        assertThat(item.get("direction").asString()).isEqualTo(direction);
        assertThat(item.get("amount").asLong()).isEqualTo(amount);
        assertThat(item.get("balanceAfter").asLong()).isEqualTo(balanceAfter);
        assertThat(UUID.fromString(item.get("transactionId").asString())).isNotNull();
    }

    private List<JsonNode> allItems(String key, String accountId, int limit) throws Exception {
        List<JsonNode> items = new ArrayList<>();
        String query = "?limit=" + limit;
        while (true) {
            JsonNode page = statement(key, accountId, query);
            assertThat(page.get("items").size()).isLessThanOrEqualTo(limit);
            page.get("items").forEach(items::add);
            if (page.get("nextCursor").isNull()) {
                return items;
            }
            query = "?limit=" + limit + "&cursor=" + encode(page.get("nextCursor").asString());
        }
    }

    private JsonNode statement(String key, String accountId, String query) throws Exception {
        HttpResponse<String> response = get("/v1/accounts/" + accountId + "/statement" + query, key);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return json.readTree(response.body());
    }

    private long ledgerBalance(String key, String accountId) throws Exception {
        HttpResponse<String> response = get("/v1/accounts/" + accountId, key);
        assertThat(response.statusCode()).isEqualTo(200);
        return json.readTree(response.body()).get("ledgerBalance").asLong();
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

    private void deposit(String accountId, long amount) throws Exception {
        HttpResponse<String> deposited = post("/simulator/deposits", null, """
                {"endToEndId": "%s", "accountId": "%s", "amount": %d, "currency": "BRL"}
                """.formatted(EndToEndIds.random(), accountId, amount));
        assertThat(deposited.statusCode()).isEqualTo(200);
    }

    // A new Idempotency-Key per call: each call is a new transfer, not a retry (ADR-0004).
    private String transfer(String key, String from, String to, long amount) throws Exception {
        HttpResponse<String> made = http.send(HttpRequest.newBuilder(uri("/v1/transfers"))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + key)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .POST(HttpRequest.BodyPublishers.ofString("""
                        {"sourceAccountId": "%s", "destinationAccountId": "%s", "amount": %d, "currency": "BRL"}
                        """.formatted(from, to, amount)))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(made.statusCode()).as(made.body()).isEqualTo(201);
        return json.readTree(made.body()).get("id").asString();
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private HttpResponse<String> get(String path, String bearer) throws Exception {
        return http.send(HttpRequest.newBuilder(uri(path)).header("Authorization", "Bearer " + bearer).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, String bearer, String body) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(uri(path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (bearer != null) {
            request.header("Authorization", "Bearer " + bearer);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }
}
