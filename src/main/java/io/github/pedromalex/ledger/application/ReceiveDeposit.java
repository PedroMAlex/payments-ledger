package io.github.pedromalex.ledger.application;

import io.github.pedromalex.ledger.domain.Deposit;
import io.github.pedromalex.ledger.domain.EndToEndId;
import io.github.pedromalex.ledger.domain.IncomingTransfer;
import io.github.pedromalex.ledger.domain.IncomingTransferNotFoundException;
import io.github.pedromalex.ledger.domain.PaymentRail;

/**
 * Handles the rail's notice that another institution sent us a transfer (issue #16). The notice is not
 * trusted: the transfer is read back from the rail, and only then credited.
 *
 * <p>The rail is asked outside any database transaction, so no lock waits on it (ADR-0008); the credit
 * itself runs in its own transaction ({@link CreditDeposit}).
 */
public class ReceiveDeposit {

    private final PaymentRail rail;
    private final CreditDeposit creditDeposit;

    public ReceiveDeposit(PaymentRail rail, CreditDeposit creditDeposit) {
        this.rail = rail;
        this.creditDeposit = creditDeposit;
    }

    public Deposit receive(EndToEndId endToEndId) {
        IncomingTransfer incoming = rail.findIncomingTransfer(endToEndId)
                .orElseThrow(IncomingTransferNotFoundException::new);
        return creditDeposit.credit(incoming);
    }
}
