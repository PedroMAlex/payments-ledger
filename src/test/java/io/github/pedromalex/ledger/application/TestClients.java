package io.github.pedromalex.ledger.application;

import io.github.pedromalex.ledger.domain.ApiKey;
import io.github.pedromalex.ledger.domain.Client;
import io.github.pedromalex.ledger.domain.ClientId;
import io.github.pedromalex.ledger.domain.ClientRole;

/** Callers for use case tests, each with a fresh key. */
final class TestClients {

    private TestClients() {
    }

    static Client client(String name) {
        return new Client(ClientId.random(), name, ClientRole.CLIENT, ApiKey.generate().hash());
    }

    static Client admin() {
        return new Client(ClientId.random(), "admin", ClientRole.ADMIN, ApiKey.generate().hash());
    }
}
