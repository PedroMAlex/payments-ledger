package io.github.pedromalex.ledger.adapters.in.web;

/** Thrown when a query parameter does not have its expected format. The message never repeats the input. */
class InvalidQueryParameterException extends RuntimeException {

    InvalidQueryParameterException(String name, String expected) {
        super(name + " must be " + expected);
    }
}
