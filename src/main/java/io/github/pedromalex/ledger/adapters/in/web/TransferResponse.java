package io.github.pedromalex.ledger.adapters.in.web;

import io.github.pedromalex.ledger.domain.InternalTransfer;
import java.util.UUID;

/** A transfer as the API shows it; the amount is in minor units (ADR-0002). */
record TransferResponse(UUID id, UUID sourceAccountId, UUID destinationAccountId, long amount, String currency) {

    static TransferResponse from(InternalTransfer transfer) {
        return new TransferResponse(
                transfer.id().value(),
                transfer.source().value(),
                transfer.destination().value(),
                transfer.amount().amountMinor(),
                transfer.amount().currency().getCurrencyCode());
    }
}
