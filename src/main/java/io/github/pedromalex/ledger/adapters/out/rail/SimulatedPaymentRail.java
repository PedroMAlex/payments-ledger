package io.github.pedromalex.ledger.adapters.out.rail;

import io.github.pedromalex.ledger.domain.EndToEndId;
import io.github.pedromalex.ledger.domain.IncomingTransfer;
import io.github.pedromalex.ledger.domain.PaymentRail;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * The simulated payment rail. It keeps in memory the transfers other institutions sent us, as a real rail
 * keeps its own book; a restart forgets them, which a simulator can afford.
 */
@Component
class SimulatedPaymentRail implements PaymentRail {

    private final Map<EndToEndId, IncomingTransfer> incoming = new ConcurrentHashMap<>();

    /**
     * Books a transfer another institution sent us. Booking the same one again is harmless, but an
     * endToEndId names a single transfer: the same id with other data is refused, as the real rail would.
     */
    IncomingTransfer bookIncoming(IncomingTransfer transfer) {
        IncomingTransfer booked = incoming.putIfAbsent(transfer.endToEndId(), transfer);
        if (booked != null && !booked.equals(transfer)) {
            throw new EndToEndIdAlreadyUsedException();
        }
        return transfer;
    }

    /** Hands a transfer the ledger refused back to its sender, so its endToEndId is free again. */
    void returnToSender(IncomingTransfer transfer) {
        incoming.remove(transfer.endToEndId(), transfer);
    }

    @Override
    public Optional<IncomingTransfer> findIncomingTransfer(EndToEndId endToEndId) {
        return Optional.ofNullable(incoming.get(endToEndId));
    }
}
