package io.github.pedromalex.ledger.application;

/** What a client sends to open an account, still unvalidated. */
public record OpenAccountCommand(String holderName, String document, String currency) {
}
