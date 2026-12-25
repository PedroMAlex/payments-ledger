package io.github.pedromalex.ledger.adapters.out.rail;

import io.github.pedromalex.ledger.domain.Deposit;
import java.util.UUID;

/** Answer to {@code POST /simulator/deposits}: the credit, the same for every notification of one transfer. */
record DepositResponse(String endToEndId, UUID accountId, long amount, String currency, UUID transactionId) {

    static DepositResponse from(Deposit deposit) {
        return new DepositResponse(deposit.endToEndId().value(), deposit.account().value(),
                deposit.amount().amountMinor(), deposit.amount().currency().getCurrencyCode(),
                deposit.transaction().value());
    }
}
