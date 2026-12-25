package io.github.pedromalex.ledger.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class EndToEndIdTest {

    // ADR-0008: E + institution (8 digits) + UTC yyyyMMddHHmm + 11 alphanumerics, 32 in all.
    @Test
    void acceptsThePixFormat() {
        assertThat(EndToEndId.of("E12345678202612281530AbCdEfGhIjK").value())
                .isEqualTo("E12345678202612281530AbCdEfGhIjK");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            "e12345678202612281530AbCdEfGhIjK",   // lowercase prefix
            "E12345678202612281530AbCdEfGhIj",    // 31 characters
            "E12345678202612281530AbCdEfGhIjKL",  // 33 characters
            "E1234567X202612281530AbCdEfGhIjK",   // letter in the institution
            "E12345678202612281530AbCdEf-hIjK",   // symbol in the random part
            "E12345678202612281530AbCdEfGhIj\n"
    })
    void refusesAnythingElse(String value) {
        assertThatThrownBy(() -> EndToEndId.of(value)).isInstanceOf(InvalidEndToEndIdException.class);
    }

    // The message never echoes what was sent.
    @Test
    void theErrorDoesNotRepeatTheInput() {
        assertThatThrownBy(() -> EndToEndId.of("Esecret"))
                .isInstanceOf(InvalidEndToEndIdException.class)
                .message().doesNotContain("secret");
    }
}
