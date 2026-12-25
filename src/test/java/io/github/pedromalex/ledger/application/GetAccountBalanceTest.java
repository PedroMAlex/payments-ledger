package io.github.pedromalex.ledger.application;

import static io.github.pedromalex.ledger.domain.Direction.CREDIT;
import static io.github.pedromalex.ledger.domain.Direction.DEBIT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.pedromalex.ledger.domain.Account;
import io.github.pedromalex.ledger.domain.AccountBalance;
import io.github.pedromalex.ledger.domain.AccountId;
import io.github.pedromalex.ledger.domain.AccountNotFoundException;
import io.github.pedromalex.ledger.domain.LedgerTransaction;
import io.github.pedromalex.ledger.domain.LedgerTransactionId;
import io.github.pedromalex.ledger.domain.Money;
import io.github.pedromalex.ledger.domain.Posting;
import io.github.pedromalex.ledger.domain.TransactionType;
import java.util.List;
import org.junit.jupiter.api.Test;

class GetAccountBalanceTest {

    private final InMemoryAccountRepository accounts = new InMemoryAccountRepository();
    private final InMemoryLedger ledger = new InMemoryLedger();
    private final OpenAccount openAccount = new OpenAccount(accounts);
    private final GetAccountBalance getBalance = new GetAccountBalance(accounts, ledger);

    @Test
    void aNewCustomerAccountHasAllThreeBalancesAtZero() {
        Account opened = openAccount.open(new OpenAccountCommand("Maria Silva", "52998224725", "BRL"));

        AccountOverview overview = getBalance.of(opened.id());

        assertThat(overview.account()).isEqualTo(opened);
        assertThat(overview.balance().ledgerBalance()).isEqualTo(Money.brl(0));
        assertThat(overview.balance().heldAmount()).isEqualTo(Money.brl(0));
        assertThat(overview.balance().availableBalance()).isEqualTo(Money.brl(0));
    }

    @Test
    void aCustomerAccountReportsItsMaterializedBalanceAndWhatIsAvailableAfterHolds() {
        Account opened = openAccount.open(new OpenAccountCommand("Maria Silva", "52998224725", "BRL"));
        accounts.setMaterializedBalance(opened.id(), new AccountBalance(Money.brl(10_000), Money.brl(2_500)));

        AccountBalance balance = getBalance.of(opened.id()).balance();

        assertThat(balance.ledgerBalance()).isEqualTo(Money.brl(10_000));
        assertThat(balance.heldAmount()).isEqualTo(Money.brl(2_500));
        assertThat(balance.availableBalance()).isEqualTo(Money.brl(7_500));
    }

    // ADR-0001 item 5 and Q3: internal accounts have no materialized balance; theirs is the sum of postings.
    @Test
    void anInternalAccountBalanceIsTheSumOfItsPostingsAndMayBeNegative() {
        Account settlement = Account.restoreInternal(AccountId.random(), Money.BRL, "settlement");
        Account customer = openAccount.open(new OpenAccountCommand("Maria Silva", "52998224725", "BRL"));
        accounts.create(settlement);
        ledger.append(transfer(settlement.id(), customer.id(), 5_000));
        ledger.append(transfer(customer.id(), settlement.id(), 1_200));

        AccountBalance balance = getBalance.of(settlement.id()).balance();

        assertThat(balance.ledgerBalance()).isEqualTo(Money.brl(-3_800));
        assertThat(balance.heldAmount()).isEqualTo(Money.brl(0));
        assertThat(balance.availableBalance()).isEqualTo(Money.brl(-3_800));
    }

    @Test
    void anUnknownAccountIsNotFound() {
        AccountId unknown = AccountId.random();

        assertThatThrownBy(() -> getBalance.of(unknown)).isInstanceOf(AccountNotFoundException.class);
    }

    private static LedgerTransaction transfer(AccountId from, AccountId to, long cents) {
        return LedgerTransaction.record(LedgerTransactionId.random(), TransactionType.INTERNAL_TRANSFER, null,
                List.of(new Posting(from, DEBIT, Money.brl(cents)), new Posting(to, CREDIT, Money.brl(cents))));
    }
}
