package io.github.pedromalex.ledger.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.pedromalex.ledger.domain.Account;
import io.github.pedromalex.ledger.domain.AccountBalance;
import io.github.pedromalex.ledger.domain.AccountId;
import io.github.pedromalex.ledger.domain.Client;
import io.github.pedromalex.ledger.domain.ClientRoleRequiredException;
import io.github.pedromalex.ledger.domain.Direction;
import io.github.pedromalex.ledger.domain.InternalTransfer;
import io.github.pedromalex.ledger.domain.LedgerTransaction;
import io.github.pedromalex.ledger.domain.LedgerTransactionId;
import io.github.pedromalex.ledger.domain.Money;
import io.github.pedromalex.ledger.domain.OperationLimit;
import io.github.pedromalex.ledger.domain.Posting;
import io.github.pedromalex.ledger.domain.TransactionType;
import io.github.pedromalex.ledger.domain.TransferNotFoundException;
import java.util.List;
import org.junit.jupiter.api.Test;

class GetInternalTransferTest {

    private final InMemoryAccountRepository accounts = new InMemoryAccountRepository();
    private final InMemoryLedger ledger = new InMemoryLedger();
    private final GetInternalTransfer getTransfer = new GetInternalTransfer(accounts, ledger);

    private final Client owner = TestClients.client("Fintech A");
    private final Client other = TestClients.client("Fintech B");
    private final Account source = open(owner, "Maria Silva");
    private final Account destination = open(other, "João Souza");

    @Test
    void theOwnerOfTheSourceReadsTheTransfer() {
        InternalTransfer made = transfer(300);

        assertThat(getTransfer.of(owner, made.id()))
                .isEqualTo(new InternalTransfer(made.id(), source.id(), destination.id(), Money.brl(300)));
    }

    // Threat T4: anyone else, the destination's owner included, gets the answer of an unknown id.
    @Test
    void anyoneElseIsToldTheTransferDoesNotExist() {
        InternalTransfer made = transfer(300);

        assertThatThrownBy(() -> getTransfer.of(other, made.id())).isInstanceOf(TransferNotFoundException.class);
        assertThatThrownBy(() -> getTransfer.of(owner, LedgerTransactionId.random()))
                .isInstanceOf(TransferNotFoundException.class);
    }

    // The id space is shared with every ledger transaction; only internal transfers are transfers here.
    @Test
    void anotherKindOfLedgerTransactionIsNoTransfer() {
        Account settlement = Account.restoreInternal(AccountId.random(), Money.BRL, "settlement");
        accounts.create(settlement);
        LedgerTransaction deposit = LedgerTransaction.record(LedgerTransactionId.random(), TransactionType.DEPOSIT,
                null, List.of(new Posting(settlement.id(), Direction.DEBIT, Money.brl(100)),
                        new Posting(source.id(), Direction.CREDIT, Money.brl(100))));
        ledger.append(deposit);

        assertThatThrownBy(() -> getTransfer.of(owner, deposit.id())).isInstanceOf(TransferNotFoundException.class);
    }

    @Test
    void anAdminReadsNoTransfer() {
        InternalTransfer made = transfer(300);

        assertThatThrownBy(() -> getTransfer.of(TestClients.admin(), made.id()))
                .isInstanceOf(ClientRoleRequiredException.class);
    }

    private InternalTransfer transfer(long amountMinor) {
        accounts.setMaterializedBalance(source.id(), AccountBalance.withoutHolds(Money.brl(1_000)));
        return new MakeInternalTransfer(accounts, ledger, OperationLimit.DEFAULT).transfer(owner,
                new InternalTransferCommand(source.id(), destination.id(), Money.brl(amountMinor)));
    }

    private Account open(Client client, String holderName) {
        return new OpenAccount(accounts).open(client, new OpenAccountCommand(holderName, "52998224725", "BRL"));
    }
}
