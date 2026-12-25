package io.github.pedromalex.ledger.domain;

/**
 * Thrown when a document is not a valid CPF or CNPJ.
 *
 * <p>The rejected input is deliberately left out of the message: it is probably someone's real
 * document, and messages end up in logs (threat T9).
 */
public class InvalidTaxIdException extends RuntimeException {

    public InvalidTaxIdException() {
        super("Document must be a valid CPF or CNPJ");
    }
}
