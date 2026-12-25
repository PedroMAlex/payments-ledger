package io.github.pedromalex.ledger.application;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.pedromalex.ledger.domain.Account;
import io.github.pedromalex.ledger.domain.AccountBalance;
import io.github.pedromalex.ledger.domain.AccountId;
import io.github.pedromalex.ledger.domain.AccountNotFoundException;
import io.github.pedromalex.ledger.domain.Client;
import io.github.pedromalex.ledger.domain.ClientRoleRequiredException;
import io.github.pedromalex.ledger.domain.Money;
import org.junit.jupiter.api.Test;

class GetAccountBalanceTest {

    private final InMemoryAccountRepository accounts = new InMemoryAccountRepository();
    private final OpenAccount openAccount = new OpenAccount(accounts);
    private final GetAccountBalance getBalance = new GetAccountBalance(accounts);
    private final Client owner = TestClients.client("Fintech A");

    @Test
    void aNewCustomerAccountHasAllThreeBalancesAtZero() {
        Account opened = openAccount.open(owner, new OpenAccountCommand("Maria Silva", "52998224725", "BRL"));

        AccountOverview overview = getBalance.of(owner, opened.id());

        assertThat(overview.account()).isEqualTo(opened);
        assertThat(overview.balance().ledgerBalance()).isEqualTo(Money.brl(0));
        assertThat(overview.balance().heldAmount()).isEqualTo(Money.brl(0));
        assertThat(overview.balance().availableBalance()).isEqualTo(Money.brl(0));
    }

    @Test
    void aCustomerAccountReportsItsMaterializedBalanceAndWhatIsAvailableAfterHolds() {
        Account opened = openAccount.open(owner, new OpenAccountCommand("Maria Silva", "52998224725", "BRL"));
        accounts.setMaterializedBalance(opened.id(), new AccountBalance(Money.brl(10_000), Money.brl(2_500)));

        AccountBalance balance = getBalance.of(owner, opened.id()).balance();

        assertThat(balance.ledgerBalance()).isEqualTo(Money.brl(10_000));
        assertThat(balance.heldAmount()).isEqualTo(Money.brl(2_500));
        assertThat(balance.availableBalance()).isEqualTo(Money.brl(7_500));
    }

    // Internal accounts belong to the system: to every client they look like accounts that do not exist.
    @Test
    void anInternalAccountIsNotFoundForAnyClient() {
        Account settlement = Account.restoreInternal(AccountId.random(), Money.BRL, "settlement");
        accounts.create(settlement);

        assertThatThrownBy(() -> getBalance.of(owner, settlement.id())).isInstanceOf(AccountNotFoundException.class);
    }

    @Test
    void anUnknownAccountIsNotFound() {
        AccountId unknown = AccountId.random();

        assertThatThrownBy(() -> getBalance.of(owner, unknown)).isInstanceOf(AccountNotFoundException.class);
    }

    // Threat T4: another client's account is reported exactly like one that does not exist.
    @Test
    void anotherClientsAccountIsNotFound() {
        Account opened = openAccount.open(owner, new OpenAccountCommand("Maria Silva", "52998224725", "BRL"));
        Client stranger = TestClients.client("Fintech B");

        assertThatThrownBy(() -> getBalance.of(stranger, opened.id())).isInstanceOf(AccountNotFoundException.class);
    }

    @Test
    void anAdministratorCannotReadAnAccount() {
        Account opened = openAccount.open(owner, new OpenAccountCommand("Maria Silva", "52998224725", "BRL"));

        assertThatThrownBy(() -> getBalance.of(TestClients.admin(), opened.id()))
                .isInstanceOf(ClientRoleRequiredException.class);
    }
}
