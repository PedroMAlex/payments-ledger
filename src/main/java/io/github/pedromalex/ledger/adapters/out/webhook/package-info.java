/**
 * Delivers outbox events to client endpoints as HTTP webhooks signed with HMAC-SHA256 over
 * {@code timestamp.body}, retrying with exponential backoff (ADR-0004, threat T5).
 */
package io.github.pedromalex.ledger.adapters.out.webhook;
