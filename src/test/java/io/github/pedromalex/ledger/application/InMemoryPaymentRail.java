package io.github.pedromalex.ledger.application;

import io.github.pedromalex.ledger.domain.EndToEndId;
import io.github.pedromalex.ledger.domain.IncomingTransfer;
import io.github.pedromalex.ledger.domain.PaymentRail;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** Stands in for the rail: only the incoming transfers a test announced exist. */
class InMemoryPaymentRail implements PaymentRail {

    private final Map<EndToEndId, IncomingTransfer> incoming = new HashMap<>();

    void announce(IncomingTransfer transfer) {
        incoming.put(transfer.endToEndId(), transfer);
    }

    @Override
    public Optional<IncomingTransfer> findIncomingTransfer(EndToEndId endToEndId) {
        return Optional.ofNullable(incoming.get(endToEndId));
    }
}
