package io.github.pedromalex.ledger.adapters.in.web;

/** Thrown when a request body is not the JSON a route expects. The message never repeats the input. */
class MalformedRequestBodyException extends RuntimeException {

    MalformedRequestBodyException() {
        super("The request body is not valid JSON for this operation");
    }
}
