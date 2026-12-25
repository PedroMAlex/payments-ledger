package io.github.pedromalex.ledger.application;

import io.github.pedromalex.ledger.domain.ApiKey;
import io.github.pedromalex.ledger.domain.Client;

/** A client just created, with its API key in clear. This is the only time the key is available. */
public record IssuedApiKey(Client client, ApiKey apiKey) {
}
