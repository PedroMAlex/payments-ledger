package io.github.pedromalex.ledger.domain;

import java.util.Optional;

/**
 * Port to the payment rail (GLOSSARY.md, "Trilho de pagamento"), the external infrastructure that settles
 * transfers between institutions. Here it is simulated; a real one would replace only its adapter.
 */
public interface PaymentRail {

    /**
     * The transfer another institution sent us with this endToEndId, as the rail knows it. A notification
     * of an incoming transfer is never trusted on its own: the ledger credits only what the rail confirms.
     */
    Optional<IncomingTransfer> findIncomingTransfer(EndToEndId endToEndId);
}
