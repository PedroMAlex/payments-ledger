package io.github.pedromalex.ledger.application;

import io.github.pedromalex.ledger.domain.Account;
import io.github.pedromalex.ledger.domain.AccountId;
import io.github.pedromalex.ledger.domain.AccountNotFoundException;
import io.github.pedromalex.ledger.domain.AccountRepository;
import io.github.pedromalex.ledger.domain.Client;
import io.github.pedromalex.ledger.domain.StatementLine;
import io.github.pedromalex.ledger.domain.StatementRepository;
import java.util.List;
import java.util.OptionalLong;

/**
 * A client application reads the statement of one of its accounts, by period and one page at a time: each
 * posting with its ledger transaction and the balance after it (issue #19; ADR-0001; threat T4).
 *
 * <p>Postings come in position order. Every write to a customer account takes its lock first (ADR-0003),
 * so for one account that is also commit order: a new posting never lands among pages already read.
 */
public class GetAccountStatement {

    private final AccountRepository accounts;
    private final StatementRepository postings;

    public GetAccountStatement(AccountRepository accounts, StatementRepository postings) {
        this.accounts = accounts;
        this.postings = postings;
    }

    public AccountStatement of(Client caller, AccountId id, StatementQuery query) {
        caller.requireClientRole();
        Account account = ownAccount(caller, id);
        // One more than asked tells whether another page exists, without counting the rest.
        List<StatementLine> lines = postings.lines(account.id(), account.currency(), query.period(),
                query.afterPosition(), query.limit() + 1);
        if (lines.size() <= query.limit()) {
            return new AccountStatement(account, lines, OptionalLong.empty());
        }
        List<StatementLine> page = lines.subList(0, query.limit());
        return new AccountStatement(account, page, OptionalLong.of(page.getLast().entry().position()));
    }

    // Another client's account, or an internal one, is reported exactly like an unknown id (threat T4).
    private Account ownAccount(Client caller, AccountId id) {
        return accounts.findById(id)
                .filter(found -> found.isOwnedBy(caller.id()))
                .orElseThrow(AccountNotFoundException::new);
    }
}
