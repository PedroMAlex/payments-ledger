package io.github.pedromalex.ledger.adapters.in.web;

/** Body of {@code POST /v1/accounts}. Every field is validated by the use case, not here. */
record OpenAccountRequest(String holderName, String document, String currency) {
}
