package io.github.pedromalex.ledger.adapters.in.web;

/** Thrown when a statement cursor was not given by this API. The message never repeats the input. */
class InvalidStatementCursorException extends RuntimeException {

    InvalidStatementCursorException() {
        super("cursor must be the nextCursor of a previous page");
    }
}
