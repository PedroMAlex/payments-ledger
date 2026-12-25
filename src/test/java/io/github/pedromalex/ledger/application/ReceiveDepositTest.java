package io.github.pedromalex.ledger.application;

import static io.github.pedromalex.ledger.domain.Direction.CREDIT;
import static io.github.pedromalex.ledger.domain.Direction.DEBIT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.pedromalex.ledger.domain.Account;
import io.github.pedromalex.ledger.domain.AccountId;
import io.github.pedromalex.ledger.domain.AccountNotFoundException;
import io.github.pedromalex.ledger.domain.AmountAboveLimitException;
import io.github.pedromalex.ledger.domain.Deposit;
import io.github.pedromalex.ledger.domain.EndToEndId;
import io.github.pedromalex.ledger.domain.IncomingTransfer;
import io.github.pedromalex.ledger.domain.IncomingTransferNotFoundException;
import io.github.pedromalex.ledger.domain.LedgerTransaction;
import io.github.pedromalex.ledger.domain.Money;
import io.github.pedromalex.ledger.domain.NonPositiveAmountException;
import io.github.pedromalex.ledger.domain.OperationLimit;
import io.github.pedromalex.ledger.domain.Posting;
import io.github.pedromalex.ledger.domain.TransactionType;
import org.junit.jupiter.api.Test;

class ReceiveDepositTest {

    private static final EndToEndId E2E = EndToEndId.of("E12345678202612281530AbCdEfGhIjK");

    private final InMemoryAccountRepository accounts = new InMemoryAccountRepository();
    private final InMemoryLedger ledger = new InMemoryLedger();
    private final InMemoryDepositRepository deposits = new InMemoryDepositRepository();
    private final InMemoryPaymentRail rail = new InMemoryPaymentRail();
    private final ReceiveDeposit receiveDeposit =
            new ReceiveDeposit(rail, new CreditDeposit(accounts, ledger, deposits, OperationLimit.DEFAULT));

    private final Account settlement = Account.restoreInternal(AccountId.random(), Money.BRL, "settlement");
    private final Account customer = new OpenAccount(accounts)
            .open(TestClients.client("Fintech A"), new OpenAccountCommand("Maria Silva", "52998224725", "BRL"));

    ReceiveDepositTest() {
        accounts.create(settlement);
    }

    // ADR-0001 and ADR-0003 item 5: a deposit debits settlement and credits the customer.
    @Test
    void creditsTheAccountAndDebitsSettlement() {
        rail.announce(new IncomingTransfer(E2E, customer.id(), Money.brl(1_050)));

        Deposit deposit = receiveDeposit.receive(E2E);

        LedgerTransaction recorded = ledger.findById(deposit.transaction()).orElseThrow();
        assertThat(recorded.type()).isEqualTo(TransactionType.DEPOSIT);
        assertThat(recorded.reference()).contains(E2E.value());
        assertThat(recorded.postings()).containsExactly(
                new Posting(settlement.id(), DEBIT, Money.brl(1_050)),
                new Posting(customer.id(), CREDIT, Money.brl(1_050)));
        assertThat(accounts.materializedBalance(customer.id()).ledgerBalance()).isEqualTo(Money.brl(1_050));
        assertThat(deposit).isEqualTo(new Deposit(E2E, customer.id(), Money.brl(1_050), deposit.transaction()));
    }

    @Test
    void depositsAddUpOnTheSameAccount() {
        EndToEndId second = EndToEndId.of("E12345678202612281531ZzZzZzZzZzZ");
        rail.announce(new IncomingTransfer(E2E, customer.id(), Money.brl(1_000)));
        rail.announce(new IncomingTransfer(second, customer.id(), Money.brl(250)));

        receiveDeposit.receive(E2E);
        receiveDeposit.receive(second);

        assertThat(accounts.materializedBalance(customer.id()).ledgerBalance()).isEqualTo(Money.brl(1_250));
        assertThat(ledger.postedBalance(customer.id(), Money.BRL)).isEqualTo(Money.brl(1_250));
        assertThat(ledger.postedBalance(settlement.id(), Money.BRL)).isEqualTo(Money.brl(-1_250));
    }

    // Threat T2: the rail may notify the same transfer again; it is credited once.
    @Test
    void theSameEndToEndIdIsCreditedOnce() {
        rail.announce(new IncomingTransfer(E2E, customer.id(), Money.brl(1_050)));

        Deposit first = receiveDeposit.receive(E2E);
        Deposit again = receiveDeposit.receive(E2E);

        assertThat(again).isEqualTo(first);
        assertThat(accounts.materializedBalance(customer.id()).ledgerBalance()).isEqualTo(Money.brl(1_050));
        assertThat(ledger.postedBalance(customer.id(), Money.BRL)).isEqualTo(Money.brl(1_050));
    }

    // The rail's book may change after a credit (the simulator forgets it on restart): a repeat reports the
    // deposit as it was credited, never what the rail says now.
    @Test
    void aRepeatReportsTheDepositAsItWasCredited() {
        rail.announce(new IncomingTransfer(E2E, customer.id(), Money.brl(1_050)));
        Deposit first = receiveDeposit.receive(E2E);
        rail.announce(new IncomingTransfer(E2E, customer.id(), Money.brl(9_999)));

        Deposit again = receiveDeposit.receive(E2E);

        assertThat(again).isEqualTo(first);
        assertThat(accounts.materializedBalance(customer.id()).ledgerBalance()).isEqualTo(Money.brl(1_050));
    }

    // The notification is not trusted: only a transfer the rail confirms is credited.
    @Test
    void refusesATransferTheRailDoesNotKnow() {
        assertThatThrownBy(() -> receiveDeposit.receive(E2E)).isInstanceOf(IncomingTransferNotFoundException.class);
        assertThat(ledger.postedBalance(customer.id(), Money.BRL)).isEqualTo(Money.brl(0));
    }

    @Test
    void refusesADepositToAnAccountThatDoesNotExist() {
        rail.announce(new IncomingTransfer(E2E, AccountId.random(), Money.brl(1_050)));

        assertThatThrownBy(() -> receiveDeposit.receive(E2E)).isInstanceOf(AccountNotFoundException.class);
        assertThat(ledger.postedBalance(settlement.id(), Money.BRL)).isEqualTo(Money.brl(0));
    }

    // Internal accounts belong to the system: no transfer from another bank lands in them.
    @Test
    void refusesADepositToAnInternalAccount() {
        rail.announce(new IncomingTransfer(E2E, settlement.id(), Money.brl(1_050)));

        assertThatThrownBy(() -> receiveDeposit.receive(E2E)).isInstanceOf(AccountNotFoundException.class);
        assertThat(ledger.postedBalance(settlement.id(), Money.BRL)).isEqualTo(Money.brl(0));
    }

    // Threat T3: the rail's amounts pass the same checks as a client's.
    @Test
    void refusesAZeroAmountAndOneAboveTheLimit() {
        EndToEndId tooBig = EndToEndId.of("E12345678202612281532TooBigTooBi");
        rail.announce(new IncomingTransfer(E2E, customer.id(), Money.brl(0)));
        rail.announce(new IncomingTransfer(tooBig, customer.id(), Money.brl(100_000_001)));

        assertThatThrownBy(() -> receiveDeposit.receive(E2E)).isInstanceOf(NonPositiveAmountException.class);
        assertThatThrownBy(() -> receiveDeposit.receive(tooBig)).isInstanceOf(AmountAboveLimitException.class);
        assertThat(ledger.postedBalance(customer.id(), Money.BRL)).isEqualTo(Money.brl(0));
        assertThat(accounts.materializedBalance(customer.id()).ledgerBalance()).isEqualTo(Money.brl(0));
    }
}
