package io.github.pedromalex.ledger.domain;

import java.time.Instant;
import java.util.Optional;

/**
 * The time span of a statement: from {@code from}, inclusive, to {@code to}, exclusive. Either end may be
 * open.
 */
public record StatementPeriod(Instant from, Instant to) {

    public StatementPeriod {
        if (from != null && to != null && !from.isBefore(to)) {
            throw new InvalidStatementPeriodException();
        }
    }

    public static StatementPeriod unbounded() {
        return new StatementPeriod(null, null);
    }

    public Optional<Instant> start() {
        return Optional.ofNullable(from);
    }

    public Optional<Instant> end() {
        return Optional.ofNullable(to);
    }

    public boolean contains(Instant instant) {
        return (from == null || !instant.isBefore(from)) && (to == null || instant.isBefore(to));
    }
}
