package io.github.pedromalex.archfixtures.compliant.domain;

public record Money(long amountMinor, String currency) {

    public Money plus(Money other) {
        return new Money(Math.addExact(amountMinor, other.amountMinor), currency);
    }
}
