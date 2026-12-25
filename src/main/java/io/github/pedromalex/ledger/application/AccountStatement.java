package io.github.pedromalex.ledger.application;

import io.github.pedromalex.ledger.domain.Account;
import io.github.pedromalex.ledger.domain.StatementLine;
import java.util.List;
import java.util.OptionalLong;

/**
 * One page of an account's statement.
 *
 * @param nextAfterPosition where the next page starts, or empty if this is the last one
 */
public record AccountStatement(Account account, List<StatementLine> lines, OptionalLong nextAfterPosition) {

    public AccountStatement {
        lines = List.copyOf(lines);
    }
}
