package io.github.pedromalex.ledger.domain;

import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A business fact recorded in the ledger as two or more postings that sum to zero (ADR-0001).
 * Immutable: a mistake is corrected by recording a reversal, never by changing this object.
 */
public final class LedgerTransaction {

    /** Matches the {@code reference} column of {@code ledger_transaction}. */
    public static final int MAX_REFERENCE_LENGTH = 200;

    private final LedgerTransactionId id;
    private final TransactionType type;
    private final String reference;
    private final LedgerTransactionId reversedTransactionId;
    private final List<Posting> postings;

    // Every factory ends here, so no transaction exists without passing these checks.
    private LedgerTransaction(LedgerTransactionId id, TransactionType type, String reference,
                              LedgerTransactionId reversedTransactionId, List<Posting> postings) {
        this.id = Objects.requireNonNull(id, "id");
        this.type = Objects.requireNonNull(type, "type");
        this.reference = requireValidReference(reference);
        this.reversedTransactionId = reversedTransactionId;
        this.postings = List.copyOf(postings);
        if ((type == TransactionType.REVERSAL) != (reversedTransactionId != null)) {
            throw new IllegalArgumentException("Only a reversal points at another transaction, and it always does");
        }
        if (id.equals(reversedTransactionId)) {
            throw new IllegalArgumentException("A transaction cannot reverse itself");
        }
        requireBalanced(this.postings);
    }

    public static LedgerTransaction record(LedgerTransactionId id, TransactionType type, String reference,
                                           List<Posting> postings) {
        if (type == TransactionType.REVERSAL) {
            throw new IllegalArgumentException("A reversal is built with reversalOf, from the transaction it cancels");
        }
        return new LedgerTransaction(id, type, reference, null, postings);
    }

    /**
     * Cancels {@code original} by recording its postings on the other side. This is the only way to
     * undo something in the ledger (GLOSSARY.md, "Estorno").
     */
    public static LedgerTransaction reversalOf(LedgerTransactionId id, LedgerTransaction original, String reference) {
        List<Posting> mirrored = new ArrayList<>();
        for (Posting posting : original.postings) {
            mirrored.add(posting.mirrored());
        }
        return new LedgerTransaction(id, TransactionType.REVERSAL, reference, original.id, mirrored);
    }

    /**
     * Rebuilds a transaction already in the ledger. The invariants are checked again, so a row that
     * was tampered with fails loudly instead of entering the domain.
     */
    public static LedgerTransaction restore(LedgerTransactionId id, TransactionType type, String reference,
                                            LedgerTransactionId reversedTransactionId, List<Posting> postings) {
        return new LedgerTransaction(id, type, reference, reversedTransactionId, postings);
    }

    public LedgerTransactionId id() {
        return id;
    }

    public TransactionType type() {
        return type;
    }

    public Optional<String> reference() {
        return Optional.ofNullable(reference);
    }

    public Optional<LedgerTransactionId> reversedTransactionId() {
        return Optional.ofNullable(reversedTransactionId);
    }

    public List<Posting> postings() {
        return postings;
    }

    private static String requireValidReference(String reference) {
        if (reference != null && (reference.isBlank() || reference.length() > MAX_REFERENCE_LENGTH)) {
            throw new IllegalArgumentException("Reference must be non-blank and at most " + MAX_REFERENCE_LENGTH + " characters");
        }
        return reference;
    }

    private static void requireBalanced(List<Posting> postings) {
        if (postings.size() < 2) {
            throw new UnbalancedTransactionException("needs at least two postings");
        }
        // Checked up front so a mixed transaction reports itself as unbalanced, not as a Money error.
        Currency currency = postings.getFirst().amount().currency();
        for (Posting posting : postings) {
            if (!posting.amount().currency().equals(currency)) {
                throw new UnbalancedTransactionException("postings in more than one currency");
            }
        }
        Money debits = sumOf(postings, Direction.DEBIT, currency);
        Money credits = sumOf(postings, Direction.CREDIT, currency);
        if (!debits.equals(credits)) {
            throw new UnbalancedTransactionException("debits differ from credits");
        }
    }

    private static Money sumOf(List<Posting> postings, Direction direction, Currency currency) {
        Money total = Money.of(0, currency);
        for (Posting posting : postings) {
            if (posting.direction() == direction) {
                total = total.plus(posting.amount());
            }
        }
        return total;
    }
}
