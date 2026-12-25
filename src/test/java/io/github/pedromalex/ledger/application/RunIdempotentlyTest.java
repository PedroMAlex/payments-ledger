package io.github.pedromalex.ledger.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.pedromalex.ledger.domain.Client;
import io.github.pedromalex.ledger.domain.IdempotencyKeyReusedException;
import io.github.pedromalex.ledger.domain.InvalidIdempotencyKeyException;
import io.github.pedromalex.ledger.domain.StoredResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.MethodSource;

/** ADR-0004, "Idempotência na entrada"; threat T2. */
class RunIdempotentlyTest {

    private static final String OPERATION = "POST /v1/transfers";
    private static final Instant NOW = Instant.parse("2026-12-25T12:00:00Z");
    private static final StoredResponse CREATED = new StoredResponse(201, "/v1/transfers/1", "{\"id\":1}");

    private final InMemoryIdempotencyKeyRepository keys = new InMemoryIdempotencyKeyRepository();
    private final RunIdempotently runIdempotently = new RunIdempotently(keys, Clock.fixed(NOW, ZoneOffset.UTC));
    private final Client caller = TestClients.client("Fintech A");
    private final AtomicInteger runs = new AtomicInteger();

    @Test
    void aRepeatedRequestGetsTheRecordedResponseWithoutRunningAgain() {
        StoredResponse first = runIdempotently.run(caller, "key-1", OPERATION, body("{\"amount\":100}"),
                operation(new StoredResponse(201, "/v1/transfers/1", "{\"id\":1}")));
        StoredResponse repeated = runIdempotently.run(caller, "key-1", OPERATION, body("{\"amount\":100}"),
                operation(new StoredResponse(201, "/v1/transfers/2", "{\"id\":2}")));

        assertThat(first).isEqualTo(new StoredResponse(201, "/v1/transfers/1", "{\"id\":1}"));
        assertThat(repeated).isEqualTo(first);
        assertThat(runs).hasValue(1);
    }

    @Test
    void theSameKeyWithAnotherBodyIsRefusedWithoutRunning() {
        runIdempotently.run(caller, "key-1", OPERATION, body("{\"amount\":100}"), operation(CREATED));

        assertThatThrownBy(() -> runIdempotently.run(caller, "key-1", OPERATION, body("{\"amount\":999}"),
                operation(CREATED))).isInstanceOf(IdempotencyKeyReusedException.class);
        assertThat(runs).hasValue(1);
    }

    // The body alone does not identify a request: the same key on another route is another request.
    @Test
    void theSameKeyAndBodyOnAnotherOperationIsRefused() {
        runIdempotently.run(caller, "key-1", OPERATION, body("{}"), operation(CREATED));

        assertThatThrownBy(() -> runIdempotently.run(caller, "key-1", "POST /v1/payments", body("{}"),
                operation(CREATED))).isInstanceOf(IdempotencyKeyReusedException.class);
        assertThat(runs).hasValue(1);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @MethodSource("blankOrTooLongKeys")
    void aMissingBlankOrTooLongKeyIsRefusedWithoutRunning(String key) {
        assertThatThrownBy(() -> runIdempotently.run(caller, key, OPERATION, body("{}"), operation(CREATED)))
                .isInstanceOf(InvalidIdempotencyKeyException.class);
        assertThat(runs).hasValue(0);
        assertThat(keys.size()).isZero();
    }

    @Test
    void aKeyOfSixtyFourCharactersIsAccepted() {
        assertThat(runIdempotently.run(caller, "x".repeat(64), OPERATION, body("{}"), operation(CREATED)))
                .isEqualTo(CREATED);
    }

    // The key is the client's own name for a request: another client may pick the same one.
    @Test
    void twoClientsMayUseTheSameKey() {
        Client other = TestClients.client("Fintech B");

        runIdempotently.run(caller, "key-1", OPERATION, body("{}"), operation(CREATED));
        runIdempotently.run(other, "key-1", OPERATION, body("{\"other\":true}"), operation(CREATED));

        assertThat(runs).hasValue(2);
    }

    private static Stream<String> blankOrTooLongKeys() {
        return Stream.of("   ", "x".repeat(65));
    }

    private Supplier<StoredResponse> operation(StoredResponse response) {
        return () -> {
            runs.incrementAndGet();
            return response;
        };
    }

    private static byte[] body(String json) {
        return json.getBytes(StandardCharsets.UTF_8);
    }
}
