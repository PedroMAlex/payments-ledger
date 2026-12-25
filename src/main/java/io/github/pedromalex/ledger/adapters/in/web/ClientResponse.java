package io.github.pedromalex.ledger.adapters.in.web;

import io.github.pedromalex.ledger.domain.Client;
import java.util.UUID;

/** Answer to {@code GET /v1/admin/clients/{id}}. Neither the key nor its hash is ever sent. */
record ClientResponse(UUID id, String name, String role) {

    static ClientResponse from(Client client) {
        return new ClientResponse(client.id().value(), client.name(), client.role().name());
    }
}
