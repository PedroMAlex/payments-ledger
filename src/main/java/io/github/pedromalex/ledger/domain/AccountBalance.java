package io.github.pedromalex.ledger.domain;

import java.util.Objects;

/**
 * The balances of an account (GLOSSARY.md): the ledger balance is the sum of its postings, and the held
 * amount is what active holds reserve. What can be spent is the difference (ADR-0001 item 6).
 */
public record AccountBalance(Money ledgerBalance, Money heldAmount) {

    public AccountBalance {
        Objects.requireNonNull(ledgerBalance, "ledgerBalance");
        Objects.requireNonNull(heldAmount, "heldAmount");
        if (!ledgerBalance.currency().equals(heldAmount.currency())) {
            throw new CurrencyMismatchException(ledgerBalance.currency(), heldAmount.currency());
        }
    }

    public static AccountBalance withoutHolds(Money ledgerBalance) {
        return new AccountBalance(ledgerBalance, Money.of(0, ledgerBalance.currency()));
    }

    public Money availableBalance() {
        return ledgerBalance.minus(heldAmount);
    }
}
