package io.github.pedromalex.ledger.adapters.in.web;

/** Body of {@code POST /v1/admin/clients}. The name is validated by the use case, not here. */
record RegisterClientRequest(String name) {
}
