package io.github.pedromalex.ledger.domain;

import java.util.Objects;

/** A posting of the statement and the ledger balance of the account right after it (issue #19). */
public record StatementLine(StatementEntry entry, Money balanceAfter) {

    public StatementLine {
        Objects.requireNonNull(entry, "entry");
        Objects.requireNonNull(balanceAfter, "balanceAfter");
    }
}
