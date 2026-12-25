package io.github.pedromalex.ledger.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Currency;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class OperationLimitTest {

    private static final long ONE_MILLION_REAIS_IN_CENTS = 100_000_000L;

    @Test
    void defaultLimitAcceptsExactlyOneMillionReais() {
        Money amount = Money.brl(ONE_MILLION_REAIS_IN_CENTS);

        assertThat(OperationLimit.DEFAULT.validate(amount)).isEqualTo(amount);
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1, -1050, Long.MIN_VALUE})
    void refusesZeroAndNegativeAmounts(long amountMinor) {
        Money amount = Money.brl(amountMinor);

        assertThatThrownBy(() -> OperationLimit.DEFAULT.validate(amount))
                .isInstanceOf(NonPositiveAmountException.class);
    }

    @ParameterizedTest
    @ValueSource(longs = {ONE_MILLION_REAIS_IN_CENTS + 1, Long.MAX_VALUE})
    void refusesAmountsAboveTheDefaultCeiling(long amountMinor) {
        Money amount = Money.brl(amountMinor);

        assertThatThrownBy(() -> OperationLimit.DEFAULT.validate(amount))
                .isInstanceOf(AmountAboveLimitException.class);
    }

    @Test
    void aConfiguredCeilingReplacesTheDefault() {
        OperationLimit tenReais = new OperationLimit(Money.brl(1000));

        assertThat(tenReais.validate(Money.brl(1000))).isEqualTo(Money.brl(1000));
        assertThatThrownBy(() -> tenReais.validate(Money.brl(1001)))
                .isInstanceOf(AmountAboveLimitException.class);
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1})
    void refusesToConfigureAZeroOrNegativeCeiling(long amountMinor) {
        assertThatThrownBy(() -> new OperationLimit(Money.brl(amountMinor)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void acceptsACeilingUpToTheLargestIntegerJavaScriptRepresentsExactly() {
        long maxSafeJavaScriptInteger = 9_007_199_254_740_991L;

        OperationLimit limit = new OperationLimit(Money.brl(maxSafeJavaScriptInteger));

        assertThat(limit.maximum()).isEqualTo(Money.brl(maxSafeJavaScriptInteger));
    }

    @ParameterizedTest
    @ValueSource(longs = {9_007_199_254_740_992L, Long.MAX_VALUE})
    void refusesACeilingAboveTheLargestIntegerJavaScriptRepresentsExactly(long amountMinor) {
        assertThatThrownBy(() -> new OperationLimit(Money.brl(amountMinor)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(longs = {1050, 0, -1050})
    void refusesAnAmountInAnotherCurrencyThanTheCeilingWhateverItsSign(long amountMinor) {
        Money dollars = Money.of(amountMinor, Currency.getInstance("USD"));

        assertThatThrownBy(() -> OperationLimit.DEFAULT.validate(dollars))
                .isInstanceOf(CurrencyMismatchException.class);
    }
}
