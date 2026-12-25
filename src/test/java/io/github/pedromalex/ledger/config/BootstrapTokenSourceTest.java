package io.github.pedromalex.ledger.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.pedromalex.ledger.domain.BootstrapToken;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BootstrapTokenSourceTest {

    private static final String TOKEN = "a3f1c9e07b2d4e6f8a0b1c2d3e4f5a6b7c8d9e0f";

    @TempDir
    Path directory;

    @Test
    void readsTheTokenFromTheEnvironmentValue() {
        Optional<BootstrapToken> token = BootstrapTokenSource.load(TOKEN, "");

        assertThat(token).hasValueSatisfying(loaded -> assertThat(loaded.matches(TOKEN)).isTrue());
    }

    @Test
    void readsTheTokenFromAFileIgnoringTheFinalNewline() throws Exception {
        Path file = Files.writeString(directory.resolve("bootstrap-token"), TOKEN + "\n");

        Optional<BootstrapToken> token = BootstrapTokenSource.load("", file.toString());

        assertThat(token).hasValueSatisfying(loaded -> assertThat(loaded.matches(TOKEN)).isTrue());
    }

    @Test
    void withoutEitherThereIsNoToken() {
        assertThat(BootstrapTokenSource.load("", "")).isEmpty();
        assertThat(BootstrapTokenSource.load(null, null)).isEmpty();
    }

    @Test
    void refusesBothAtOnce() throws Exception {
        Path file = Files.writeString(directory.resolve("bootstrap-token"), TOKEN);

        assertThatThrownBy(() -> BootstrapTokenSource.load(TOKEN, file.toString()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void refusesAShortTokenWithoutShowingIt() {
        assertThatThrownBy(() -> BootstrapTokenSource.load("short-token", ""))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining("short-token");
    }

    @Test
    void anUnreadableFileFailsTheStart() {
        assertThatThrownBy(() -> BootstrapTokenSource.load("", directory.resolve("missing").toString()))
                .isInstanceOf(RuntimeException.class);
    }
}
