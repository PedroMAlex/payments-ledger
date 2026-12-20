/**
 * The REST API: controllers, request and response DTOs, API key authentication, the {@code Idempotency-Key}
 * filter, rate limiting and the mapping from domain errors to HTTP responses.
 *
 * <p>Amounts cross this boundary as integer minor units plus an explicit currency (ADR-0002). This adapter
 * calls use cases and never touches persistence directly (ADR-0005, rule 4).
 */
package io.github.pedromalex.ledger.adapters.in.web;
