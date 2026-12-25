package io.github.pedromalex.ledger.application;

import io.github.pedromalex.ledger.domain.DepositRepository;
import io.github.pedromalex.ledger.domain.EndToEndId;
import io.github.pedromalex.ledger.domain.LedgerTransactionId;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** Stands in for the deposit table: one ledger transaction per endToEndId, like its primary key. */
class InMemoryDepositRepository implements DepositRepository {

    private final Map<EndToEndId, LedgerTransactionId> deposits = new HashMap<>();

    @Override
    public Optional<LedgerTransactionId> findTransaction(EndToEndId endToEndId) {
        return Optional.ofNullable(deposits.get(endToEndId));
    }

    @Override
    public void record(EndToEndId endToEndId, LedgerTransactionId transaction) {
        if (deposits.putIfAbsent(endToEndId, transaction) != null) {
            throw new IllegalStateException("Deposit already recorded");
        }
    }
}
