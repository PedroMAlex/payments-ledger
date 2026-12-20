package io.github.pedromalex.archfixtures.violations.floatingpoint.domain;

/** Breaks rule 7: a money value held in a double. */
public class Fee {

    private double amount;

    public Fee(long amountMinor) {
        this.amount = amountMinor / 100.0;
    }
}
