package io.github.pedromalex.ledger.application;

import io.github.pedromalex.ledger.domain.InvalidStatementPageSizeException;
import io.github.pedromalex.ledger.domain.StatementPeriod;
import java.util.Objects;

/**
 * Which page of a statement a client asks for.
 *
 * @param afterPosition the position of the last posting of the previous page, or 0 for the first page
 * @param limit         how many postings at most
 */
public record StatementQuery(StatementPeriod period, long afterPosition, int limit) {

    /** Keeps one page, and the work behind it, small. */
    public static final int MAX_LIMIT = 200;

    public StatementQuery {
        Objects.requireNonNull(period, "period");
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new InvalidStatementPageSizeException(MAX_LIMIT);
        }
        if (afterPosition < 0) {
            throw new IllegalArgumentException("afterPosition must not be negative");
        }
    }

    public static StatementQuery firstPage(StatementPeriod period, int limit) {
        return new StatementQuery(period, 0, limit);
    }
}
