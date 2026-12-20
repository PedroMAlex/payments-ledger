/**
 * The simulated payment rail (Pix-like): resolves Pix keys, accepts transfer orders by {@code endToEndId},
 * answers settled, failed or nothing at all, and exports a settlement statement for reconciliation.
 *
 * <p>It implements the {@code PaymentRail} port, so a real rail would replace only this package.
 */
package io.github.pedromalex.ledger.adapters.out.rail;
