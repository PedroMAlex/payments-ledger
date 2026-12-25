package io.github.pedromalex.ledger.domain;

import static io.github.pedromalex.ledger.domain.Direction.CREDIT;
import static io.github.pedromalex.ledger.domain.Direction.DEBIT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Currency;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class LedgerTransactionTest {

    private static final AccountId ALICE = new AccountId(UUID.fromString("00000000-0000-0000-0000-00000000000a"));
    private static final AccountId BOB = new AccountId(UUID.fromString("00000000-0000-0000-0000-00000000000b"));

    @Test
    void recordsATransactionWhoseDebitsEqualItsCredits() {
        LedgerTransaction transfer = LedgerTransaction.record(
                LedgerTransactionId.random(), TransactionType.INTERNAL_TRANSFER, "transfer-1",
                List.of(new Posting(ALICE, DEBIT, Money.brl(1050)), new Posting(BOB, CREDIT, Money.brl(1050))));

        assertThat(transfer.type()).isEqualTo(TransactionType.INTERNAL_TRANSFER);
        assertThat(transfer.reference()).contains("transfer-1");
        assertThat(transfer.reversedTransactionId()).isEmpty();
        assertThat(transfer.postings()).containsExactly(
                new Posting(ALICE, DEBIT, Money.brl(1050)), new Posting(BOB, CREDIT, Money.brl(1050)));
    }

    @Test
    void refusesATransactionWhoseDebitsDoNotEqualItsCredits() {
        List<Posting> unbalanced = List.of(
                new Posting(ALICE, DEBIT, Money.brl(1050)), new Posting(BOB, CREDIT, Money.brl(1049)));

        assertThatThrownBy(() -> record(unbalanced)).isInstanceOf(UnbalancedTransactionException.class);
    }

    @Test
    void refusesATransactionWithFewerThanTwoPostings() {
        assertThatThrownBy(() -> record(List.of())).isInstanceOf(UnbalancedTransactionException.class);
        assertThatThrownBy(() -> record(List.of(new Posting(ALICE, DEBIT, Money.brl(1)))))
                .isInstanceOf(UnbalancedTransactionException.class);
    }

    // Each side balances on its own, so only the single-currency rule can catch this one.
    @Test
    void refusesATransactionThatMixesCurrencies() {
        Money dollars = Money.of(500, Currency.getInstance("USD"));
        List<Posting> mixed = List.of(
                new Posting(ALICE, DEBIT, Money.brl(500)), new Posting(BOB, CREDIT, Money.brl(500)),
                new Posting(ALICE, DEBIT, dollars), new Posting(BOB, CREDIT, dollars));

        assertThatThrownBy(() -> record(mixed)).isInstanceOf(UnbalancedTransactionException.class);
    }

    // Direction carries the sign, so a zero or negative amount is never valid (ADR-0002 item 4).
    @ParameterizedTest
    @ValueSource(longs = {0, -1050})
    void refusesAPostingWithANonPositiveAmount(long amountMinor) {
        assertThatThrownBy(() -> new Posting(ALICE, DEBIT, Money.brl(amountMinor)))
                .isInstanceOf(NonPositiveAmountException.class);
    }

    @Test
    void aReversalMirrorsThePostingsOfTheTransactionItCancels() {
        LedgerTransaction original = record(List.of(
                new Posting(ALICE, DEBIT, Money.brl(1050)), new Posting(BOB, CREDIT, Money.brl(1050))));
        LedgerTransactionId reversalId = LedgerTransactionId.random();

        LedgerTransaction reversal = LedgerTransaction.reversalOf(reversalId, original, "chargeback-7");

        assertThat(reversal.id()).isEqualTo(reversalId);
        assertThat(reversal.type()).isEqualTo(TransactionType.REVERSAL);
        assertThat(reversal.reference()).contains("chargeback-7");
        assertThat(reversal.reversedTransactionId()).contains(original.id());
        assertThat(reversal.postings()).containsExactly(
                new Posting(ALICE, CREDIT, Money.brl(1050)), new Posting(BOB, DEBIT, Money.brl(1050)));
    }

    // A reversal without the transaction it cancels would be a correction with no trail.
    @Test
    void aReversalCanOnlyBeBuiltFromTheTransactionItCancels() {
        List<Posting> postings = List.of(
                new Posting(ALICE, DEBIT, Money.brl(1050)), new Posting(BOB, CREDIT, Money.brl(1050)));

        assertThatThrownBy(() -> LedgerTransaction.record(
                LedgerTransactionId.random(), TransactionType.REVERSAL, null, postings))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aTransactionCannotReverseItself() {
        LedgerTransaction original = record(List.of(
                new Posting(ALICE, DEBIT, Money.brl(1050)), new Posting(BOB, CREDIT, Money.brl(1050))));

        assertThatThrownBy(() -> LedgerTransaction.reversalOf(original.id(), original, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // The column holds 200 characters; a longer reference must fail here, not as a SQL error.
    @Test
    void refusesABlankOrOverlongReference() {
        List<Posting> postings = List.of(
                new Posting(ALICE, DEBIT, Money.brl(1050)), new Posting(BOB, CREDIT, Money.brl(1050)));

        assertThatThrownBy(() -> LedgerTransaction.record(
                LedgerTransactionId.random(), TransactionType.INTERNAL_TRANSFER, " ", postings))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> LedgerTransaction.record(
                LedgerTransactionId.random(), TransactionType.INTERNAL_TRANSFER, "r".repeat(201), postings))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // restore rebuilds rows read from the database; a tampered row must not enter the domain.
    @Test
    void refusesToRestoreATransactionThatDoesNotBalance() {
        List<Posting> unbalanced = List.of(
                new Posting(ALICE, DEBIT, Money.brl(1050)), new Posting(BOB, CREDIT, Money.brl(1)));

        assertThatThrownBy(() -> LedgerTransaction.restore(
                LedgerTransactionId.random(), TransactionType.INTERNAL_TRANSFER, null, null, unbalanced))
                .isInstanceOf(UnbalancedTransactionException.class);
    }

    @Test
    void refusesToRestoreAReversalWithoutTheTransactionItCancelsOrAnythingElseWithOne() {
        List<Posting> postings = List.of(
                new Posting(ALICE, DEBIT, Money.brl(1050)), new Posting(BOB, CREDIT, Money.brl(1050)));

        assertThatThrownBy(() -> LedgerTransaction.restore(
                LedgerTransactionId.random(), TransactionType.REVERSAL, null, null, postings))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> LedgerTransaction.restore(
                LedgerTransactionId.random(), TransactionType.DEPOSIT, null, LedgerTransactionId.random(), postings))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static LedgerTransaction record(List<Posting> postings) {
        return LedgerTransaction.record(LedgerTransactionId.random(), TransactionType.INTERNAL_TRANSFER, null, postings);
    }
}
