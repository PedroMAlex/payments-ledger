package io.github.pedromalex.ledger.domain;

import java.util.Objects;

/**
 * Who calls the API: a client application or an administrator, known by the
 * hash of its API key.
 */
public record Client(ClientId id, String name, ClientRole role, ApiKeyHash apiKeyHash) {

    /** Matches the {@code name} column of {@code client}. */
    public static final int MAX_NAME_LENGTH = 100;

    public Client {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(apiKeyHash, "apiKeyHash");
        name = requireValidName(name);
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
