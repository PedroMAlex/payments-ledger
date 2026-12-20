/**
 * The heart of the ledger: {@code Money}, accounts, ledger transactions and their postings, holds,
 * payments, external transfers, and the ports (interfaces) the domain needs from the outside world.
 *
 * <p>Depends on nothing outside the JDK: no Spring, JPA or JDBC types or annotations (ADR-0005, rule 1),
 * and never uses {@code double} or {@code float} for anything (rule 7; ADR-0002). That keeps every money
 * rule, such as "a ledger transaction always sums to zero", testable with plain unit tests.
 */
package io.github.pedromalex.ledger.domain;
