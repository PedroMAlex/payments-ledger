package io.github.pedromalex.ledger.domain;

/**
 * The side of a posting. The amount is always positive and the direction carries the sign
 * (ADR-0002 item 4). On a customer account a credit raises the balance and a debit lowers it.
 */
public enum Direction {
    DEBIT,
    CREDIT;

    public Direction opposite() {
        return this == DEBIT ? CREDIT : DEBIT;
    }
}
