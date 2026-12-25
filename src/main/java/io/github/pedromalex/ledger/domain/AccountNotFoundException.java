package io.github.pedromalex.ledger.domain;

/**
 * Thrown when an account does not exist. Once clients authenticate, an account of another client is
 * reported with this same exception, so the two cases cannot be told apart (threat T4).
 */
public class AccountNotFoundException extends RuntimeException {

    public AccountNotFoundException() {
        super("Account not found");
    }
}
