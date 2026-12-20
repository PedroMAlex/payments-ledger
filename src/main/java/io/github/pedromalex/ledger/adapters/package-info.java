/**
 * Adapters connect the domain to the outside world: {@code in} adapters receive requests,
 * {@code out} adapters implement domain ports.
 *
 * <p>Adapters may depend on {@code application} and {@code domain}, never the reverse (ADR-0005, rule 3),
 * and never on each other (rule 4).
 */
package io.github.pedromalex.ledger.adapters;
