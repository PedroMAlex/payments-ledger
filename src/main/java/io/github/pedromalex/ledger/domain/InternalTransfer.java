package io.github.pedromalex.ledger.domain;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Money moved between two accounts of this system, settled at once (GLOSSARY.md). Its id is the id of the
 * ledger transaction that records it: the ledger is the only record of a transfer (ADR-0001).
 */
public record InternalTransfer(LedgerTransactionId id, AccountId source, AccountId destination, Money amount) {

    public InternalTransfer {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(destination, "destination");
        Objects.requireNonNull(amount, "amount");
    }

    /**
     * The transfer a ledger transaction records, if it records one: its debit names the source and its credit
     * the destination.
     */
    public static Optional<InternalTransfer> recordedBy(LedgerTransaction transaction) {
        if (transaction.type() != TransactionType.INTERNAL_TRANSFER) {
            return Optional.empty();
        }
        Posting debit = onlyPosting(transaction, Direction.DEBIT);
        Posting credit = onlyPosting(transaction, Direction.CREDIT);
        return Optional.of(new InternalTransfer(transaction.id(), debit.account(), credit.account(), debit.amount()));
    }

    private static Posting onlyPosting(LedgerTransaction transaction, Direction direction) {
        List<Posting> matching = transaction.postings().stream()
                .filter(posting -> posting.direction() == direction)
                .toList();
        if (matching.size() != 1) {
            throw new IllegalStateException("An internal transfer has exactly one debit and one credit");
        }
        return matching.getFirst();
    }
}
