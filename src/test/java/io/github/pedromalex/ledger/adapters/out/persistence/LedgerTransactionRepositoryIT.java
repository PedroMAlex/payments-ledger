package io.github.pedromalex.ledger.adapters.out.persistence;

import static io.github.pedromalex.ledger.domain.Direction.CREDIT;
import static io.github.pedromalex.ledger.domain.Direction.DEBIT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.pedromalex.ledger.domain.Account;
import io.github.pedromalex.ledger.domain.AccountId;
import io.github.pedromalex.ledger.domain.AccountRepository;
import io.github.pedromalex.ledger.domain.ApiKey;
import io.github.pedromalex.ledger.domain.Client;
import io.github.pedromalex.ledger.domain.ClientId;
import io.github.pedromalex.ledger.domain.ClientRepository;
import io.github.pedromalex.ledger.domain.ClientRole;
import io.github.pedromalex.ledger.domain.LedgerTransaction;
import io.github.pedromalex.ledger.domain.LedgerTransactionId;
import io.github.pedromalex.ledger.domain.LedgerTransactionRepository;
import io.github.pedromalex.ledger.domain.Money;
import io.github.pedromalex.ledger.domain.Posting;
import io.github.pedromalex.ledger.domain.TransactionAlreadyReversedException;
import io.github.pedromalex.ledger.domain.TaxId;
import io.github.pedromalex.ledger.domain.TransactionType;
import io.github.pedromalex.ledger.support.IntegrationTest;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class LedgerTransactionRepositoryIT extends IntegrationTest {

    private final AccountId alice = AccountId.random();
    private final AccountId bob = AccountId.random();
    private final AccountId fees = AccountId.random();

    @Autowired
    private LedgerTransactionRepository ledger;

    @Autowired
    private AccountRepository accounts;

    @Autowired
    private ClientRepository clients;

    // Every customer account belongs to a registered client (threat T4).
    private ClientId owner;

    // Postings must point at existing accounts (V3__create_accounts.sql).
    @BeforeEach
    void createAccounts() {
        for (AccountId account : List.of(alice, bob, fees)) {
            accounts.create(Account.openCustomer(account, owner(), "Test", TaxId.of("52998224725"), Money.BRL));
        }
    }

    @Test
    void readsBackAnAppendedTransactionWithItsPostingsInOrder() {
        LedgerTransaction transfer = LedgerTransaction.record(
                LedgerTransactionId.random(), TransactionType.INTERNAL_TRANSFER, "transfer-42",
                List.of(new Posting(alice, DEBIT, Money.brl(1100)),
                        new Posting(bob, CREDIT, Money.brl(1000)),
                        new Posting(fees, CREDIT, Money.brl(100))));

        ledger.append(transfer);

        assertThat(ledger.findById(transfer.id())).hasValueSatisfying(found -> {
            assertThat(found.type()).isEqualTo(TransactionType.INTERNAL_TRANSFER);
            assertThat(found.reference()).contains("transfer-42");
            assertThat(found.reversedTransactionId()).isEmpty();
            assertThat(found.postings()).containsExactly(
                    new Posting(alice, DEBIT, Money.brl(1100)),
                    new Posting(bob, CREDIT, Money.brl(1000)),
                    new Posting(fees, CREDIT, Money.brl(100)));
        });
    }

    @Test
    void readsBackAReversalPointingAtTheTransactionItCancels() {
        LedgerTransaction original = appendedTransfer();
        LedgerTransaction reversal = LedgerTransaction.reversalOf(LedgerTransactionId.random(), original, null);

        ledger.append(reversal);

        assertThat(ledger.findById(reversal.id())).hasValueSatisfying(found -> {
            assertThat(found.type()).isEqualTo(TransactionType.REVERSAL);
            assertThat(found.reference()).isEmpty();
            assertThat(found.reversedTransactionId()).contains(original.id());
            assertThat(found.postings()).containsExactly(
                    new Posting(alice, CREDIT, Money.brl(500)), new Posting(bob, DEBIT, Money.brl(500)));
        });
    }

    @Test
    void refusesToReverseTheSameTransactionTwice() {
        LedgerTransaction original = appendedTransfer();
        ledger.append(LedgerTransaction.reversalOf(LedgerTransactionId.random(), original, null));

        LedgerTransaction secondReversal = LedgerTransaction.reversalOf(LedgerTransactionId.random(), original, null);

        assertThatThrownBy(() -> ledger.append(secondReversal)).isInstanceOf(TransactionAlreadyReversedException.class);
        assertThat(ledger.findById(secondReversal.id())).isEmpty();
    }

    @Test
    void findsNothingForAnUnknownId() {
        assertThat(ledger.findById(LedgerTransactionId.random())).isEmpty();
    }

    private LedgerTransaction appendedTransfer() {
        LedgerTransaction transfer = LedgerTransaction.record(
                LedgerTransactionId.random(), TransactionType.INTERNAL_TRANSFER, null,
                List.of(new Posting(alice, DEBIT, Money.brl(500)), new Posting(bob, CREDIT, Money.brl(500))));
        ledger.append(transfer);
        return transfer;
    }

    private ClientId owner() {
        if (owner == null) {
            Client client = new Client(ClientId.random(), "Fintech", ClientRole.CLIENT, ApiKey.generate().hash());
            clients.create(client);
            owner = client.id();
        }
        return owner;
    }
}
