package io.github.pedromalex.ledger.application;

import static io.github.pedromalex.ledger.domain.Direction.CREDIT;
import static io.github.pedromalex.ledger.domain.Direction.DEBIT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.pedromalex.ledger.domain.Account;
import io.github.pedromalex.ledger.domain.AccountBalance;
import io.github.pedromalex.ledger.domain.AccountId;
import io.github.pedromalex.ledger.domain.AccountNotFoundException;
import io.github.pedromalex.ledger.domain.AmountAboveLimitException;
import io.github.pedromalex.ledger.domain.Client;
import io.github.pedromalex.ledger.domain.ClientRoleRequiredException;
import io.github.pedromalex.ledger.domain.CurrencyMismatchException;
import io.github.pedromalex.ledger.domain.DestinationAccountNotFoundException;
import io.github.pedromalex.ledger.domain.InsufficientFundsException;
import io.github.pedromalex.ledger.domain.InternalTransfer;
import io.github.pedromalex.ledger.domain.LedgerTransaction;
import io.github.pedromalex.ledger.domain.Money;
import io.github.pedromalex.ledger.domain.NonPositiveAmountException;
import io.github.pedromalex.ledger.domain.OperationLimit;
import io.github.pedromalex.ledger.domain.Posting;
import io.github.pedromalex.ledger.domain.SameAccountTransferException;
import io.github.pedromalex.ledger.domain.TaxId;
import io.github.pedromalex.ledger.domain.TransactionType;
import java.util.Currency;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MakeInternalTransferTest {

    private final InMemoryAccountRepository accounts = new InMemoryAccountRepository();
    private final InMemoryLedger ledger = new InMemoryLedger();
    private final MakeInternalTransfer makeTransfer =
            new MakeInternalTransfer(accounts, ledger, OperationLimit.DEFAULT);

    private final Client owner = TestClients.client("Fintech A");
    private final Client other = TestClients.client("Fintech B");
    private final Account source = open(owner, "Maria Silva");
    private final Account destination = open(other, "João Souza");

    // ADR-0001: a transfer debits the source, credits the destination and moves both balances.
    @Test
    void movesMoneyFromTheSourceToTheDestination() {
        fund(source, 1_000);

        InternalTransfer transfer = makeTransfer.transfer(owner,
                new InternalTransferCommand(source.id(), destination.id(), Money.brl(300)));

        LedgerTransaction recorded = ledger.findById(transfer.id()).orElseThrow();
        assertThat(recorded.type()).isEqualTo(TransactionType.INTERNAL_TRANSFER);
        assertThat(recorded.postings()).containsExactly(
                new Posting(source.id(), DEBIT, Money.brl(300)),
                new Posting(destination.id(), CREDIT, Money.brl(300)));
        assertThat(accounts.materializedBalance(source.id()).ledgerBalance()).isEqualTo(Money.brl(700));
        assertThat(accounts.materializedBalance(destination.id()).ledgerBalance()).isEqualTo(Money.brl(300));
        assertThat(transfer).isEqualTo(
                new InternalTransfer(transfer.id(), source.id(), destination.id(), Money.brl(300)));
    }

    // Threat T1: what can be spent is the available balance, and a refused transfer records nothing.
    @Test
    void refusesATransferAboveTheAvailableBalance() {
        accounts.setMaterializedBalance(source.id(), new AccountBalance(Money.brl(1_000), Money.brl(800)));

        assertThatThrownBy(() -> makeTransfer.transfer(owner,
                new InternalTransferCommand(source.id(), destination.id(), Money.brl(201))))
                .isInstanceOf(InsufficientFundsException.class);

        assertThat(ledger.postedBalance(destination.id(), Money.BRL)).isEqualTo(Money.brl(0));
        assertThat(accounts.materializedBalance(source.id()).ledgerBalance()).isEqualTo(Money.brl(1_000));
        assertThat(accounts.materializedBalance(destination.id()).ledgerBalance()).isEqualTo(Money.brl(0));
    }

    @Test
    void spendsTheWholeAvailableBalance() {
        accounts.setMaterializedBalance(source.id(), new AccountBalance(Money.brl(1_000), Money.brl(800)));

        makeTransfer.transfer(owner, new InternalTransferCommand(source.id(), destination.id(), Money.brl(200)));

        assertThat(accounts.materializedBalance(source.id()).availableBalance()).isEqualTo(Money.brl(0));
    }

    // ADR-0003 item 2: A→B and B→A lock in the same order, the database's ascending uuid order. Its first
    // byte compares unsigned, so 8… comes after 1…, unlike UUID.compareTo, which reads it as negative.
    @Test
    void locksBothAccountsInAscendingIdOrderWhicheverWayTheMoneyGoes() {
        Account low = openWithId(owner, "10000000-0000-4000-8000-000000000000");
        Account high = openWithId(owner, "80000000-0000-4000-8000-000000000000");
        fund(low, 1_000);
        fund(high, 1_000);

        makeTransfer.transfer(owner, new InternalTransferCommand(high.id(), low.id(), Money.brl(100)));
        makeTransfer.transfer(owner, new InternalTransferCommand(low.id(), high.id(), Money.brl(100)));

        assertThat(accounts.lockOrder()).containsExactly(low.id(), high.id(), low.id(), high.id());
    }

    @Test
    void refusesATransferToTheSourceAccountItself() {
        fund(source, 1_000);

        assertThatThrownBy(() -> makeTransfer.transfer(owner,
                new InternalTransferCommand(source.id(), source.id(), Money.brl(100))))
                .isInstanceOf(SameAccountTransferException.class);

        assertThat(accounts.lockOrder()).isEmpty();
        assertThat(accounts.materializedBalance(source.id()).ledgerBalance()).isEqualTo(Money.brl(1_000));
    }

    // Threat T4: debiting another client's account fails exactly like debiting one that does not exist.
    @Test
    void refusesASourceAccountOfAnotherClientLikeAnUnknownOne() {
        fund(destination, 1_000);

        assertThatThrownBy(() -> makeTransfer.transfer(owner,
                new InternalTransferCommand(destination.id(), source.id(), Money.brl(100))))
                .isInstanceOf(AccountNotFoundException.class);
        assertThatThrownBy(() -> makeTransfer.transfer(owner,
                new InternalTransferCommand(AccountId.random(), source.id(), Money.brl(100))))
                .isInstanceOf(AccountNotFoundException.class);

        assertThat(accounts.lockOrder()).isEmpty();
        assertThat(accounts.materializedBalance(destination.id()).ledgerBalance()).isEqualTo(Money.brl(1_000));
    }

    @Test
    void anAdminMovesNoMoney() {
        assertThatThrownBy(() -> makeTransfer.transfer(TestClients.admin(),
                new InternalTransferCommand(source.id(), destination.id(), Money.brl(100))))
                .isInstanceOf(ClientRoleRequiredException.class);
    }

    // Money only moves between customer accounts: an internal account is no destination for a client.
    @Test
    void refusesAnUnknownOrInternalDestination() {
        fund(source, 1_000);
        Account settlement = Account.restoreInternal(AccountId.random(), Money.BRL, "settlement");
        accounts.create(settlement);

        assertThatThrownBy(() -> makeTransfer.transfer(owner,
                new InternalTransferCommand(source.id(), AccountId.random(), Money.brl(100))))
                .isInstanceOf(DestinationAccountNotFoundException.class);
        assertThatThrownBy(() -> makeTransfer.transfer(owner,
                new InternalTransferCommand(source.id(), settlement.id(), Money.brl(100))))
                .isInstanceOf(DestinationAccountNotFoundException.class);

        assertThat(accounts.materializedBalance(source.id()).ledgerBalance()).isEqualTo(Money.brl(1_000));
    }

    // Threat T3: the per-operation rules hold for transfers as for deposits.
    @Test
    void refusesAnAmountOutsideTheOperationLimit() {
        fund(source, 200_000_000);

        assertThatThrownBy(() -> makeTransfer.transfer(owner,
                new InternalTransferCommand(source.id(), destination.id(), Money.brl(100_000_001))))
                .isInstanceOf(AmountAboveLimitException.class);
        assertThatThrownBy(() -> makeTransfer.transfer(owner,
                new InternalTransferCommand(source.id(), destination.id(), Money.brl(0))))
                .isInstanceOf(NonPositiveAmountException.class);

        assertThat(accounts.lockOrder()).isEmpty();
    }

    // ADR-0002: the ledger never converts, so both accounts must hold the transfer's currency.
    @Test
    void refusesADestinationInAnotherCurrency() {
        fund(source, 1_000);
        Account dollars = Account.openCustomer(AccountId.random(), other.id(), "John Smith",
                TaxId.of("52998224725"), Currency.getInstance("USD"));
        accounts.create(dollars);

        assertThatThrownBy(() -> makeTransfer.transfer(owner,
                new InternalTransferCommand(source.id(), dollars.id(), Money.brl(100))))
                .isInstanceOf(CurrencyMismatchException.class);

        assertThat(accounts.lockOrder()).isEmpty();
    }

    private Account openWithId(Client client, String id) {
        Account account = Account.openCustomer(new AccountId(UUID.fromString(id)), client.id(), "Maria Silva",
                TaxId.of("52998224725"), Money.BRL);
        accounts.create(account);
        return account;
    }

    private Account open(Client client, String holderName) {
        return new OpenAccount(accounts).open(client, new OpenAccountCommand(holderName, "52998224725", "BRL"));
    }

    private void fund(Account account, long amountMinor) {
        accounts.setMaterializedBalance(account.id(), AccountBalance.withoutHolds(Money.brl(amountMinor)));
    }
}
