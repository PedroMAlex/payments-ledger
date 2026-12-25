package io.github.pedromalex.ledger.adapters.out.persistence;

import static io.github.pedromalex.ledger.domain.Direction.CREDIT;
import static io.github.pedromalex.ledger.domain.Direction.DEBIT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.pedromalex.ledger.domain.Account;
import io.github.pedromalex.ledger.domain.AccountBalance;
import io.github.pedromalex.ledger.domain.AccountId;
import io.github.pedromalex.ledger.domain.AccountRepository;
import io.github.pedromalex.ledger.domain.AccountType;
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
import io.github.pedromalex.ledger.domain.TaxId;
import io.github.pedromalex.ledger.domain.TransactionType;
import io.github.pedromalex.ledger.support.IntegrationTest;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

class AccountRepositoryIT extends IntegrationTest {

    @Autowired
    private AccountRepository accounts;

    @Autowired
    private ClientRepository clients;

    // Every customer account belongs to a registered client (threat T4).
    private ClientId owner;

    @Autowired
    private LedgerTransactionRepository ledger;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void readsBackACustomerAccountWithAZeroMaterializedBalance() {
        Account opened = Account.openCustomer(AccountId.random(), owner(), "Maria Silva", TaxId.of("52998224725"), Money.BRL);

        accounts.create(opened);

        assertThat(accounts.findById(opened.id())).contains(opened);
        assertThat(accounts.materializedBalance(opened.id()))
                .isEqualTo(new AccountBalance(Money.brl(0), Money.brl(0)));
    }

    @Test
    void readsBackTheInternalAccountsCreatedByTheMigration() {
        Account settlement = internalAccount("settlement");

        assertThat(settlement.type()).isEqualTo(AccountType.INTERNAL);
        assertThat(settlement.currency()).isEqualTo(Money.BRL);
        assertThat(settlement.taxId()).isEmpty();
        assertThatThrownBy(() -> accounts.materializedBalance(settlement.id())).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void findsNothingForAnUnknownId() {
        assertThat(accounts.findById(AccountId.random())).isEmpty();
    }

    @Test
    void thePostedBalanceIsCreditsMinusDebits() {
        Account customer = Account.openCustomer(AccountId.random(), owner(), "Maria Silva", TaxId.of("11222333000181"), Money.BRL);
        accounts.create(customer);
        Account fees = internalAccount("fees");
        Money before = ledger.postedBalance(fees.id(), Money.BRL);

        ledger.append(transfer(customer.id(), fees.id(), 700));
        ledger.append(transfer(fees.id(), customer.id(), 200));

        assertThat(ledger.postedBalance(fees.id(), Money.BRL)).isEqualTo(before.plus(Money.brl(500)));
        assertThat(ledger.postedBalance(customer.id(), Money.BRL)).isEqualTo(Money.brl(-500));
    }

    @Test
    void anAccountWithoutPostingsHasAZeroPostedBalance() {
        Account customer = Account.openCustomer(AccountId.random(), owner(), "Maria Silva", TaxId.of("52998224725"), Money.BRL);
        accounts.create(customer);

        assertThat(ledger.postedBalance(customer.id(), Money.BRL)).isEqualTo(Money.brl(0));
    }

    private Account internalAccount(String name) {
        AccountId id = new AccountId(jdbc.sql("SELECT id FROM account WHERE type = 'INTERNAL' AND holder_name = :name")
                .param("name", name)
                .query(java.util.UUID.class)
                .single());
        return accounts.findById(id).orElseThrow();
    }

    private static LedgerTransaction transfer(AccountId from, AccountId to, long cents) {
        return LedgerTransaction.record(LedgerTransactionId.random(), TransactionType.INTERNAL_TRANSFER, null,
                List.of(new Posting(from, DEBIT, Money.brl(cents)), new Posting(to, CREDIT, Money.brl(cents))));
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
