package io.github.pedromalex.ledger.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * Who calls the API: a client application or an administrator, known by the
 * hash of its API key.
 *
 * @param revokedAt when an administrator revoked the key, or {@code null} while it is valid
 */
public record Client(ClientId id, String name, ClientRole role, ApiKeyHash apiKeyHash, Instant revokedAt) {

    /** Matches the {@code name} column of {@code client}. */
    public static final int MAX_NAME_LENGTH = 100;

    public Client {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(apiKeyHash, "apiKeyHash");
        name = requireValidName(name);
    }

    /** A client just registered, whose key is valid. */
    public Client(ClientId id, String name, ClientRole role, ApiKeyHash apiKeyHash) {
        this(id, name, role, apiKeyHash, null);
    }

    public boolean isRevoked() {
        return revokedAt != null;
    }

    public boolean isAdmin() {
        return role == ClientRole.ADMIN;
    }

    /** @throws AdminRoleRequiredException unless this is an administrator */
    public void requireAdmin() {
        if (!isAdmin()) {
            throw new AdminRoleRequiredException();
        }
    }

    /** @throws ClientRoleRequiredException if this is an administrator */
    public void requireClientRole() {
        if (isAdmin()) {
            throw new ClientRoleRequiredException();
        }
    }

    private static String requireValidName(String name) {
        if (name == null || name.isBlank()) {
            throw new InvalidClientNameException("must not be blank");
        }
        String stripped = name.strip();
        if (stripped.length() > MAX_NAME_LENGTH) {
            throw new InvalidClientNameException("must have at most " + MAX_NAME_LENGTH + " characters");
        }
        if (stripped.chars().anyMatch(Character::isISOControl)) {
            throw new InvalidClientNameException("must not contain control characters");
        }
        return stripped;
    }
}
