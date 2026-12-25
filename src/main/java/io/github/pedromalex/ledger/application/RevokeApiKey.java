package io.github.pedromalex.ledger.application;

import io.github.pedromalex.ledger.domain.AdminKeyNotRevocableException;
import io.github.pedromalex.ledger.domain.Client;
import io.github.pedromalex.ledger.domain.ClientId;
import io.github.pedromalex.ledger.domain.ClientNotFoundException;
import io.github.pedromalex.ledger.domain.ClientRepository;

/**
 * An administrator revokes a client's API key: from then on every request that presents it is refused
 * (threat T4). The client keeps its accounts; it just cannot reach them with that key.
 */
public class RevokeApiKey {

    private final ClientRepository clients;

    public RevokeApiKey(ClientRepository clients) {
        this.clients = clients;
    }

    public void revoke(Client caller, ClientId id) {
        caller.requireAdmin();
        Client target = clients.findById(id).orElseThrow(ClientNotFoundException::new);
        if (target.isAdmin()) {
            throw new AdminKeyNotRevocableException();
        }
        clients.revoke(id);
    }
}
