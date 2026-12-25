package io.github.pedromalex.ledger.application;

import io.github.pedromalex.ledger.domain.Client;
import io.github.pedromalex.ledger.domain.ClientId;
import io.github.pedromalex.ledger.domain.ClientNotFoundException;
import io.github.pedromalex.ledger.domain.ClientRepository;

/** An administrator reads a registered client. The API key is never part of it: only its hash is kept. */
public class GetClient {

    private final ClientRepository clients;

    public GetClient(ClientRepository clients) {
        this.clients = clients;
    }

    public Client get(Client caller, ClientId id) {
        caller.requireAdmin();
        return clients.findById(id).orElseThrow(ClientNotFoundException::new);
    }
}
