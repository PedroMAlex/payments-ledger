package io.github.pedromalex.ledger.domain;

import java.util.Currency;
import java.util.List;

/** Port to the postings of one account, read for its statement (issue #19; ADR-0001). */
public interface StatementRepository {

    /**
     * The postings of the account after {@code afterPosition}, dated within the period, in position order, at
     * most {@code limit} of them, each with the account's ledger balance right after it.
     *
     * <p>The balance counts every earlier posting of the account, listed or not. A posting dated before the
     * period may still come after one inside it, since the date is when its transaction started, not when it
     * committed; it is not listed, but it moves the balances after it.
     *
     * @throws MoneyOverflowException if a balance does not fit in a {@code long}
     */
    List<StatementLine> lines(AccountId account, Currency currency, StatementPeriod period, long afterPosition,
                              int limit);
}
