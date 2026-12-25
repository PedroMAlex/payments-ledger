package io.github.pedromalex.ledger.adapters.in.web;

/** Thrown when a request that moves money carries no amount at all. */
class MissingAmountException extends RuntimeException {

    MissingAmountException() {
        super("Amount is required");
    }
}
