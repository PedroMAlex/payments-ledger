package io.github.pedromalex.ledger;

import io.github.pedromalex.ledger.support.IntegrationTest;
import org.junit.jupiter.api.Test;

/** The Spring context starts against the real database, with every migration applied. */
class ApplicationStartsIT extends IntegrationTest {

    @Test
    void contextLoads() {
    }
}
