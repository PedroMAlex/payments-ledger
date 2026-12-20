/**
 * PostgreSQL persistence: JPA entities, repositories, the {@code SELECT … FOR UPDATE} account locks
 * (ADR-0003), the outbox queries with {@code SKIP LOCKED} (ADR-0004) and the Flyway migrations.
 *
 * <p>The only package allowed to use JPA, JDBC or SQL (ADR-0005, rule 6). Ledger tables are append-only:
 * nothing here issues {@code UPDATE} or {@code DELETE} against them (ADR-0001).
 */
package io.github.pedromalex.ledger.adapters.out.persistence;
