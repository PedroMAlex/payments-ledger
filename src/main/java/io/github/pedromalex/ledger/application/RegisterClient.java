package io.github.pedromalex.ledger.application;

import io.github.pedromalex.ledger.domain.ApiKey;
import io.github.pedromalex.ledger.domain.Client;
import io.github.pedromalex.ledger.domain.ClientId;
import io.github.pedromalex.ledger.domain.ClientRepository;
import io.github.pedromalex.ledger.domain.ClientRole;

/**
 * An administrator registers a client application and receives its API key, once (PRD #3, story 58).
 * Only the key's hash is stored, so the key can never be shown again.
 */
public class RegisterClient {

    private final ClientRepository clients;

    public RegisterClient(ClientRepository clients) {
        this.clients = clients;
    }

    public IssuedApiKey register(Client caller, String name) {
        caller.requireAdmin();
        ApiKey apiKey = ApiKey.generate();
        Client client = new Client(ClientId.random(), name, ClientRole.CLIENT, apiKey.hash());
        clients.create(client);
        return new IssuedApiKey(client, apiKey);
    }
}
