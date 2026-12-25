package io.github.pedromalex.ledger.adapters.in.web;

import java.util.Optional;

/** Reads the credential of an {@code Authorization: Bearer <credential>} header (RFC 6750). */
final class BearerCredentials {

    private static final String SCHEME = "Bearer ";

    private BearerCredentials() {
    }

    static Optional<String> from(String authorizationHeader) {
        // The scheme is case-insensitive (RFC 9110, section 11.1).
        if (authorizationHeader == null || !authorizationHeader.regionMatches(true, 0, SCHEME, 0, SCHEME.length())) {
            return Optional.empty();
        }
        return Optional.of(authorizationHeader.substring(SCHEME.length()).strip());
    }
}
