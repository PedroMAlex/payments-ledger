package io.github.pedromalex.ledger.domain;

/**
 * Who an account belongs to (GLOSSARY.md, "Conta"). Only customer accounts have a materialized balance,
 * a balance check and a lock; internal accounts are a sum of postings and may go negative (ADR-0001
 * item 5, ADR-0003 item 5).
 */
public enum AccountType {
    CUSTOMER,
    INTERNAL
}
