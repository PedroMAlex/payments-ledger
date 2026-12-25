package io.github.pedromalex.ledger.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Currency;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class MoneyTest {

    private static final Currency USD = Currency.getInstance("USD");

    @Test
    void addsAmountsInTheSameCurrency() {
        Money sum = Money.brl(1050).plus(Money.brl(250));

        assertThat(sum).isEqualTo(Money.brl(1300));
    }

    @Test
    void refusesToAddDifferentCurrencies() {
        Money dollars = Money.of(100, USD);

        assertThatThrownBy(() -> Money.brl(100).plus(dollars))
                .isInstanceOf(CurrencyMismatchException.class);
    }

    @Test
    void refusesASumThatOverflowsInsteadOfWrappingAround() {
        Money nearMax = Money.brl(Long.MAX_VALUE);

        assertThatThrownBy(() -> nearMax.plus(Money.brl(1)))
                .isInstanceOf(MoneyOverflowException.class);
    }

    @Test
    void subtractsAndMayGoBelowZeroBecauseBalancesCan() {
        Money difference = Money.brl(100).minus(Money.brl(250));

        assertThat(difference).isEqualTo(Money.brl(-150));
    }

    @Test
    void refusesASubtractionThatOverflows() {
        Money nearMin = Money.brl(Long.MIN_VALUE);

        assertThatThrownBy(() -> nearMin.minus(Money.brl(1)))
                .isInstanceOf(MoneyOverflowException.class);
    }

    @Test
    void refusesAMissingCurrency() {
        assertThatThrownBy(() -> Money.of(100, null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void acceptsBrlFromClientInput() {
        assertThat(Money.fromClientInput(1050, "BRL")).isEqualTo(Money.brl(1050));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"USD", "brl", "XYZ", "BRL "})
    void refusesAnyOtherCurrencyFromClientInput(String currencyCode) {
        assertThatThrownBy(() -> Money.fromClientInput(1050, currencyCode))
                .isInstanceOf(UnsupportedCurrencyException.class);
    }

    @Test
    void refusesToSubtractDifferentCurrencies() {
        Money dollars = Money.of(100, USD);

        assertThatThrownBy(() -> Money.brl(100).minus(dollars))
                .isInstanceOf(CurrencyMismatchException.class);
    }
}
