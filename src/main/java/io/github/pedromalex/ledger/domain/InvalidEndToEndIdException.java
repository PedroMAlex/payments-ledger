package io.github.pedromalex.ledger.domain;

/** Thrown when an endToEndId does not have the Pix format. The message never repeats the input. */
public class InvalidEndToEndIdException extends RuntimeException {

    public InvalidEndToEndIdException() {
        super("endToEndId must be E, 8 digits, 12 digits of UTC time and 11 letters or digits");
    }
}
