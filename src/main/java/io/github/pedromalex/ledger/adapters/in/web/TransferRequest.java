package io.github.pedromalex.ledger.adapters.in.web;

/**
 * Body of {@code POST /v1/transfers}. The ids arrive as text so that a malformed one is answered like an
 * unknown one, and the amount as a boxed number so that a missing one is told apart from zero.
 */
record TransferRequest(String sourceAccountId, String destinationAccountId, Long amount, String currency) {
}
