package io.github.pedromalex.ledger.application;

import io.github.pedromalex.ledger.domain.ApiKey;
import io.github.pedromalex.ledger.domain.Client;
import io.github.pedromalex.ledger.domain.ClientRepository;
import io.github.pedromalex.ledger.domain.UnauthenticatedException;

/**
 * Finds who is calling from the API key a request presents. The key is looked up by its SHA-256, the only
 * form stored (threat T4). A revoked key is refused exactly like one that was never issued.
 */
public class AuthenticateApiKey {

    private final ClientRepository clients;

    public AuthenticateApiKey(ClientRepository clients) {
        this.clients = clients;
    }

    public Client authenticate(String presentedKey) {
        return ApiKey.parse(presentedKey)
                .flatMap(key -> clients.findByApiKeyHash(key.hash()))
                .filter(client -> !client.isRevoked())
                .orElseThrow(UnauthenticatedException::new);
    }
}
