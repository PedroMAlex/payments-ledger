package io.github.pedromalex.ledger.adapters.in.web;

import io.github.pedromalex.ledger.domain.Client;
import java.time.Instant;
import java.util.UUID;

/**
 * Answer to {@code GET /v1/admin/clients/{id}}. Neither the key nor its hash is ever sent. {@code revokedAt}
 * is {@code null} while the key is valid.
 */
record ClientResponse(UUID id, String name, String role, Instant revokedAt) {

    static ClientResponse from(Client client) {
        return new ClientResponse(client.id().value(), client.name(), client.role().name(), client.revokedAt());
    }
}
