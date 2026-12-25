package io.github.pedromalex.ledger.adapters.in.web;

import io.github.pedromalex.ledger.application.IssuedApiKey;
import java.util.UUID;

/**
 * Answer to the bootstrap and to {@code POST /v1/admin/clients}: the only answer that ever carries an
 * API key in clear (threat T4). Only its hash is stored, so it cannot be shown again.
 */
record IssuedApiKeyResponse(UUID id, String name, String role, String apiKey) {

    static IssuedApiKeyResponse from(IssuedApiKey issued) {
        return new IssuedApiKeyResponse(issued.client().id().value(), issued.client().name(),
                issued.client().role().name(), issued.apiKey().reveal());
    }
}
