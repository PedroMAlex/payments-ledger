/**
 * Use cases: one class per operation (open an account, transfer, authorize, capture, refund, reconcile…).
 *
 * <p>Depends only on {@code domain} (ADR-0005, rule 2). Transactions and locking are applied around use cases
 * by {@code config} and implemented by the persistence adapter, so the use cases stay plain Java.
 */
package io.github.pedromalex.ledger.application;
