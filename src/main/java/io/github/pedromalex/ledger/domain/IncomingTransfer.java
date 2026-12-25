package io.github.pedromalex.ledger.domain;

import java.util.Objects;

/**
 * A transfer another institution sent to an account of this system, as the payment rail reports it. The
 * amount is not validated here: the use case that credits it applies the movement rules (threat T3).
 */
public record IncomingTransfer(EndToEndId endToEndId, AccountId destination, Money amount) {

    public IncomingTransfer {
        Objects.requireNonNull(endToEndId, "endToEndId");
        Objects.requireNonNull(destination, "destination");
        Objects.requireNonNull(amount, "amount");
    }
}
