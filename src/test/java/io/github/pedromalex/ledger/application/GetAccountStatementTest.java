package io.github.pedromalex.ledger.application;

import static io.github.pedromalex.ledger.domain.Direction.CREDIT;
import static io.github.pedromalex.ledger.domain.Direction.DEBIT;
import static io.github.pedromalex.ledger.domain.TransactionType.DEPOSIT;
import static io.github.pedromalex.ledger.domain.TransactionType.INTERNAL_TRANSFER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.pedromalex.ledger.domain.Account;
import io.github.pedromalex.ledger.domain.AccountId;
import io.github.pedromalex.ledger.domain.AccountNotFoundException;
import io.github.pedromalex.ledger.domain.Client;
import io.github.pedromalex.ledger.domain.ClientRoleRequiredException;
import io.github.pedromalex.ledger.domain.InvalidStatementPageSizeException;
import io.github.pedromalex.ledger.domain.Money;
import io.github.pedromalex.ledger.domain.StatementEntry;
import io.github.pedromalex.ledger.domain.StatementLine;
import io.github.pedromalex.ledger.domain.StatementPeriod;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Issue #19: a client reads the postings of one of its accounts (ADR-0001; threat T4). */
class GetAccountStatementTest {

    private static final Instant DAY_1 = Instant.parse("2026-12-01T10:00:00Z");
    private static final Instant DAY_2 = Instant.parse("2026-12-02T10:00:00Z");
    private static final Instant DAY_3 = Instant.parse("2026-12-03T10:00:00Z");

    private final InMemoryAccountRepository accounts = new InMemoryAccountRepository();
    private final InMemoryStatementRepository postings = new InMemoryStatementRepository();
    private final GetAccountStatement getStatement = new GetAccountStatement(accounts, postings);

    private final Client owner = TestClients.client("Fintech A");
    private final Account account = new OpenAccount(accounts)
            .open(owner, new OpenAccountCommand("Maria Silva", "52998224725", "BRL"));

    // ADR-0001: each line carries its ledger transaction and the balance right after it.
    @Test
    void showsEachPostingWithTheBalanceAfterIt() {
        StatementEntry deposit = postings.record(account.id(), DEPOSIT, CREDIT, Money.brl(1_000), DAY_1);
        StatementEntry transfer = postings.record(account.id(), INTERNAL_TRANSFER, DEBIT, Money.brl(300), DAY_2);

        AccountStatement statement = getStatement.of(owner, account.id(), StatementQuery.firstPage(
                StatementPeriod.unbounded(), 50));

        assertThat(statement.lines()).containsExactly(
                new StatementLine(deposit, Money.brl(1_000)),
                new StatementLine(transfer, Money.brl(700)));
        assertThat(statement.nextAfterPosition()).isEmpty();
    }

    // A page knows where the next one starts, and the balance carries over from the pages before it.
    @Test
    void pagesThroughThePostingsKeepingTheRunningBalance() {
        StatementEntry first = postings.record(account.id(), DEPOSIT, CREDIT, Money.brl(1_000), DAY_1);
        StatementEntry second = postings.record(account.id(), INTERNAL_TRANSFER, DEBIT, Money.brl(300), DAY_1);
        StatementEntry third = postings.record(account.id(), INTERNAL_TRANSFER, DEBIT, Money.brl(200), DAY_2);

        AccountStatement page1 = getStatement.of(owner, account.id(),
                StatementQuery.firstPage(StatementPeriod.unbounded(), 2));
        AccountStatement page2 = getStatement.of(owner, account.id(), new StatementQuery(
                StatementPeriod.unbounded(), page1.nextAfterPosition().orElseThrow(), 2));

        assertThat(page1.lines()).containsExactly(
                new StatementLine(first, Money.brl(1_000)), new StatementLine(second, Money.brl(700)));
        assertThat(page2.lines()).containsExactly(new StatementLine(third, Money.brl(500)));
        assertThat(page2.nextAfterPosition()).isEmpty();
    }

    // The period picks the lines, but the balance still counts every posting before them.
    @Test
    void aPeriodShowsOnlyItsPostingsWithTheirTrueBalances() {
        postings.record(account.id(), DEPOSIT, CREDIT, Money.brl(1_000), DAY_1);
        StatementEntry inside = postings.record(account.id(), INTERNAL_TRANSFER, DEBIT, Money.brl(300), DAY_2);
        postings.record(account.id(), INTERNAL_TRANSFER, DEBIT, Money.brl(200), DAY_3);

        AccountStatement statement = getStatement.of(owner, account.id(),
                StatementQuery.firstPage(new StatementPeriod(DAY_2, DAY_3), 50));

        assertThat(statement.lines()).containsExactly(new StatementLine(inside, Money.brl(700)));
    }

    // Threat T4: another client's account is reported exactly like an unknown one.
    @Test
    void anAccountOfAnotherClientIsReportedLikeAnUnknownOne() {
        postings.record(account.id(), DEPOSIT, CREDIT, Money.brl(1_000), DAY_1);
        Client other = TestClients.client("Fintech B");
        StatementQuery query = StatementQuery.firstPage(StatementPeriod.unbounded(), 50);

        assertThatThrownBy(() -> getStatement.of(other, account.id(), query))
                .isInstanceOf(AccountNotFoundException.class);
        assertThatThrownBy(() -> getStatement.of(owner, AccountId.random(), query))
                .isInstanceOf(AccountNotFoundException.class);
    }

    @Test
    void anAdministratorHasNoAccountsToRead() {
        assertThatThrownBy(() -> getStatement.of(TestClients.admin(), account.id(),
                StatementQuery.firstPage(StatementPeriod.unbounded(), 50)))
                .isInstanceOf(ClientRoleRequiredException.class);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, 201})
    void refusesAPageSizeOutsideOneTo200(int limit) {
        assertThatThrownBy(() -> getStatement.of(owner, account.id(),
                StatementQuery.firstPage(StatementPeriod.unbounded(), limit)))
                .isInstanceOf(InvalidStatementPageSizeException.class);
    }
}
