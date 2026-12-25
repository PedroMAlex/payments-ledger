package io.github.pedromalex.ledger.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

class TaxIdTest {

    // Well-known valid examples, checked by hand against the official check-digit rules.
    private static final String VALID_CPF = "52998224725";
    private static final String VALID_CNPJ = "11222333000181";

    @Test
    void acceptsAValidCpf() {
        assertThat(TaxId.of(VALID_CPF).digits()).isEqualTo(VALID_CPF);
    }

    @Test
    void acceptsAValidCnpj() {
        assertThat(TaxId.of(VALID_CNPJ).digits()).isEqualTo(VALID_CNPJ);
    }

    @Test
    void acceptsTheUsualPunctuationAndKeepsOnlyTheDigits() {
        assertThat(TaxId.of("529.982.247-25").digits()).isEqualTo(VALID_CPF);
        assertThat(TaxId.of("11.222.333/0001-81").digits()).isEqualTo(VALID_CNPJ);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            "52998224724",      // CPF with a wrong check digit
            "11222333000182",   // CNPJ with a wrong check digit
            "11111111111",      // repeated digits pass the arithmetic but are not real documents
            "00000000000000",
            "5299822472",       // too short
            "529982247250",     // twelve digits: neither CPF nor CNPJ
            "5299822472a",
            "529 982 247 25",
    })
    void refusesAnythingThatIsNotAValidCpfOrCnpj(String input) {
        assertThatThrownBy(() -> TaxId.of(input)).isInstanceOf(InvalidTaxIdException.class);
    }

    @Test
    void neverPutsTheRejectedInputInTheErrorMessage() {
        assertThatThrownBy(() -> TaxId.of("52998224724"))
                .message().doesNotContain("52998224724").doesNotContain("529982247");
    }

    // Threat T9: a TaxId that ends up in a log line or an exception shows only its last two digits.
    @Test
    void printsMasked() {
        assertThat(TaxId.of(VALID_CPF).toString()).isEqualTo("***.***.***-25").doesNotContain("529982");
        assertThat(TaxId.of(VALID_CNPJ)).hasToString("**.***.***/****-81");
    }

    @Test
    void isEqualByItsDigits() {
        assertThat(TaxId.of("529.982.247-25")).isEqualTo(TaxId.of(VALID_CPF));
    }
}
