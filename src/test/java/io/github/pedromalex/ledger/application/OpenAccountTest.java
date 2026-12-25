package io.github.pedromalex.ledger.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.pedromalex.ledger.domain.Account;
import io.github.pedromalex.ledger.domain.AccountType;
import io.github.pedromalex.ledger.domain.Client;
import io.github.pedromalex.ledger.domain.ClientRoleRequiredException;
import io.github.pedromalex.ledger.domain.InvalidHolderNameException;
import io.github.pedromalex.ledger.domain.InvalidTaxIdException;
import io.github.pedromalex.ledger.domain.Money;
import io.github.pedromalex.ledger.domain.TaxId;
import io.github.pedromalex.ledger.domain.UnsupportedCurrencyException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class OpenAccountTest {

    private static final String CPF = "52998224725";

    private final InMemoryAccountRepository accounts = new InMemoryAccountRepository();
    private final OpenAccount openAccount = new OpenAccount(accounts);
    private final Client caller = TestClients.client("Fintech A");

    @Test
    void opensACustomerAccountInBrl() {
        Account opened = openAccount.open(caller, new OpenAccountCommand("Maria Silva", CPF, "BRL"));

        assertThat(opened.type()).isEqualTo(AccountType.CUSTOMER);
        assertThat(opened.currency()).isEqualTo(Money.BRL);
        assertThat(opened.holderName()).isEqualTo("Maria Silva");
        assertThat(opened.taxId()).contains(TaxId.of(CPF));
        assertThat(accounts.findById(opened.id())).contains(opened);
    }

    @Test
    void theAccountBelongsToTheClientThatOpensIt() {
        Account opened = openAccount.open(caller, new OpenAccountCommand("Maria Silva", CPF, "BRL"));

        assertThat(opened.isOwnedBy(caller.id())).isTrue();
        assertThat(opened.isOwnedBy(TestClients.client("Fintech B").id())).isFalse();
    }

    // PRD #3, story 60: an administrator registers clients and never holds money.
    @Test
    void anAdministratorCannotOpenAnAccount() {
        assertThatThrownBy(() -> openAccount.open(TestClients.admin(), new OpenAccountCommand("Maria Silva", CPF, "BRL")))
                .isInstanceOf(ClientRoleRequiredException.class);
        assertThat(accounts.size()).isZero();
    }

    @Test
    void givesEveryAccountADifferentRandomId() {
        Account first = openAccount.open(caller, new OpenAccountCommand("Maria Silva", CPF, "BRL"));
        Account second = openAccount.open(caller, new OpenAccountCommand("Maria Silva", CPF, "BRL"));

        assertThat(first.id()).isNotEqualTo(second.id());
        assertThat(first.id().value().version()).isEqualTo(4);
    }

    @Test
    void trimsTheHolderName() {
        Account opened = openAccount.open(caller, new OpenAccountCommand("  Maria Silva ", CPF, "BRL"));

        assertThat(opened.holderName()).isEqualTo("Maria Silva");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "Maria\nSilva"})
    void refusesAMissingOrMalformedHolderName(String holderName) {
        assertThatThrownBy(() -> openAccount.open(caller, new OpenAccountCommand(holderName, CPF, "BRL")))
                .isInstanceOf(InvalidHolderNameException.class);
    }

    @Test
    void refusesAHolderNameLongerThanTheColumn() {
        String tooLong = "M".repeat(Account.MAX_HOLDER_NAME_LENGTH + 1);

        assertThatThrownBy(() -> openAccount.open(caller, new OpenAccountCommand(tooLong, CPF, "BRL")))
                .isInstanceOf(InvalidHolderNameException.class);
    }

    @Test
    void refusesAnInvalidDocument() {
        assertThatThrownBy(() -> openAccount.open(caller, new OpenAccountCommand("Maria Silva", "52998224724", "BRL")))
                .isInstanceOf(InvalidTaxIdException.class);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"USD", "brl"})
    void refusesAnyCurrencyButBrl(String currency) {
        assertThatThrownBy(() -> openAccount.open(caller, new OpenAccountCommand("Maria Silva", CPF, currency)))
                .isInstanceOf(UnsupportedCurrencyException.class);
    }
}
