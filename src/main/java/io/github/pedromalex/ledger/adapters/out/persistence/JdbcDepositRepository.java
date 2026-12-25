package io.github.pedromalex.ledger.adapters.out.persistence;

import io.github.pedromalex.ledger.domain.DepositRepository;
import io.github.pedromalex.ledger.domain.EndToEndId;
import io.github.pedromalex.ledger.domain.LedgerTransactionId;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Plain JDBC over {@code deposit} (V6__create_deposits.sql). It only inserts and selects. */
@Repository
class JdbcDepositRepository implements DepositRepository {

    private final JdbcClient jdbc;

    JdbcDepositRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<LedgerTransactionId> findTransaction(EndToEndId endToEndId) {
        return jdbc.sql("SELECT ledger_transaction_id FROM deposit WHERE end_to_end_id = :id")
                .param("id", endToEndId.value())
                .query(UUID.class)
                .optional()
                .map(LedgerTransactionId::new);
    }

    // MANDATORY: the record means "credited", so it only exists in the transaction that appends the credit.
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(EndToEndId endToEndId, LedgerTransactionId transaction) {
        jdbc.sql("INSERT INTO deposit (end_to_end_id, ledger_transaction_id) VALUES (:id, :transaction)")
                .param("id", endToEndId.value())
                .param("transaction", transaction.value())
                .update();
    }
}
