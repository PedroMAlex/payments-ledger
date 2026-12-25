package io.github.pedromalex.ledger.config;

import io.github.pedromalex.ledger.domain.BootstrapToken;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Reads the bootstrap token from an environment variable ({@code LEDGER_BOOTSTRAP_TOKEN}) or a file
 * ({@code LEDGER_BOOTSTRAP_TOKEN_PATH}), never from the database or the repository. Neither configured
 * means no bootstrap: normal once the administrator exists.
 */
final class BootstrapTokenSource {

    private BootstrapTokenSource() {
    }

    static Optional<BootstrapToken> load(String token, String path) {
        boolean hasToken = token != null && !token.isEmpty();
        boolean hasPath = path != null && !path.isBlank();
        if (hasToken && hasPath) {
            // Two sources that could disagree: refuse to guess which one the operator meant.
            throw new IllegalStateException("Configure the bootstrap token as a value or as a file, not both");
        }
        if (hasToken) {
            return Optional.of(BootstrapToken.of(token));
        }
        if (hasPath) {
            return Optional.of(BootstrapToken.of(readFile(Path.of(path))));
        }
        return Optional.empty();
    }

    // Editors and `echo` leave a final newline that is not part of the token.
    private static String readFile(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8).stripTrailing();
        } catch (IOException unreadable) {
            // The path is configuration, not a secret, so it may appear in the message.
            throw new UncheckedIOException("Cannot read the bootstrap token file " + path, unreadable);
        }
    }
}
