package io.github.pedromalex.ledger.adapters.in.web;

import io.github.pedromalex.ledger.application.GetInternalTransfer;
import io.github.pedromalex.ledger.application.InternalTransferCommand;
import io.github.pedromalex.ledger.application.MakeInternalTransfer;
import io.github.pedromalex.ledger.domain.AccountId;
import io.github.pedromalex.ledger.domain.AccountNotFoundException;
import io.github.pedromalex.ledger.domain.Client;
import io.github.pedromalex.ledger.domain.DestinationAccountNotFoundException;
import io.github.pedromalex.ledger.domain.InternalTransfer;
import io.github.pedromalex.ledger.domain.LedgerTransactionId;
import io.github.pedromalex.ledger.domain.Money;
import io.github.pedromalex.ledger.domain.TransferNotFoundException;
import java.net.URI;
import java.util.function.Supplier;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Internal transfers between customer accounts (issue #17). The caller comes first in each method, so a
 * request without a valid key is refused before its body or path is read (threat T4).
 *
 * <p>No Idempotency-Key yet: issue #18 adds it to every route that moves money (ADR-0004, threat T2).
 */
@RestController
@RequestMapping("/v1/transfers")
class TransferController {

    private final MakeInternalTransfer makeTransfer;
    private final GetInternalTransfer getTransfer;

    TransferController(MakeInternalTransfer makeTransfer, GetInternalTransfer getTransfer) {
        this.makeTransfer = makeTransfer;
        this.getTransfer = getTransfer;
    }

    @PostMapping
    ResponseEntity<TransferResponse> transfer(Client caller, @RequestBody TransferRequest request) {
        if (request.amount() == null) {
            throw new MissingAmountException();
        }
        InternalTransferCommand command = new InternalTransferCommand(
                parseAccountId(request.sourceAccountId(), AccountNotFoundException::new),
                parseAccountId(request.destinationAccountId(), DestinationAccountNotFoundException::new),
                Money.fromClientInput(request.amount(), request.currency()));
        InternalTransfer transfer = makeTransfer.transfer(caller, command);
        return ResponseEntity.created(URI.create("/v1/transfers/" + transfer.id().value()))
                .body(TransferResponse.from(transfer));
    }

    @GetMapping("/{id}")
    TransferResponse read(Client caller, @PathVariable String id) {
        LedgerTransactionId transferId = PathIds.parse(id).map(LedgerTransactionId::new)
                .orElseThrow(TransferNotFoundException::new);
        return TransferResponse.from(getTransfer.of(caller, transferId));
    }

    private static AccountId parseAccountId(String id, Supplier<RuntimeException> notFound) {
        return PathIds.parse(id).map(AccountId::new).orElseThrow(notFound);
    }
}
