package io.github.pedromalex.ledger.adapters.in.web;

import io.github.pedromalex.ledger.application.GetInternalTransfer;
import io.github.pedromalex.ledger.application.InternalTransferCommand;
import io.github.pedromalex.ledger.application.MakeInternalTransfer;
import io.github.pedromalex.ledger.application.RunIdempotently;
import io.github.pedromalex.ledger.domain.AccountId;
import io.github.pedromalex.ledger.domain.AccountNotFoundException;
import io.github.pedromalex.ledger.domain.Client;
import io.github.pedromalex.ledger.domain.DestinationAccountNotFoundException;
import io.github.pedromalex.ledger.domain.InternalTransfer;
import io.github.pedromalex.ledger.domain.LedgerTransactionId;
import io.github.pedromalex.ledger.domain.Money;
import io.github.pedromalex.ledger.domain.StoredResponse;
import io.github.pedromalex.ledger.domain.TransferNotFoundException;
import java.util.function.Supplier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Internal transfers between customer accounts (issue #17). The caller comes first in each method, so a
 * request without a valid key is refused before its body or path is read (threat T4).
 *
 * <p>A transfer moves money, so it requires an {@code Idempotency-Key}: a repetition gets the first answer
 * and moves nothing again (issue #18; ADR-0004; threat T2). The body arrives as bytes because the key
 * protects the exact body that was sent.
 */
@RestController
@RequestMapping("/v1/transfers")
class TransferController {

    private static final String OPERATION = "POST /v1/transfers";

    private final RunIdempotently runIdempotently;
    private final MakeInternalTransfer makeTransfer;
    private final GetInternalTransfer getTransfer;
    private final JsonMapper json;

    TransferController(RunIdempotently runIdempotently, MakeInternalTransfer makeTransfer,
                       GetInternalTransfer getTransfer, JsonMapper json) {
        this.runIdempotently = runIdempotently;
        this.makeTransfer = makeTransfer;
        this.getTransfer = getTransfer;
        this.json = json;
    }

    // Only JSON, as before the body was read as bytes: anything else still gets 415.
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<String> transfer(Client caller,
                                    @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
                                    @RequestBody byte[] body) {
        // The body is read inside, after the key is checked: a reused key is refused whatever the new body is.
        StoredResponse response = runIdempotently.run(caller, idempotencyKey, OPERATION, body,
                () -> created(makeTransfer.transfer(caller, command(body))));
        ResponseEntity.BodyBuilder answer = ResponseEntity.status(response.status())
                .contentType(MediaType.APPLICATION_JSON);
        if (response.location() != null) {
            answer.header(HttpHeaders.LOCATION, response.location());
        }
        return answer.body(response.body());
    }

    @GetMapping("/{id}")
    TransferResponse read(Client caller, @PathVariable String id) {
        LedgerTransactionId transferId = PathIds.parse(id).map(LedgerTransactionId::new)
                .orElseThrow(TransferNotFoundException::new);
        return TransferResponse.from(getTransfer.of(caller, transferId));
    }

    private InternalTransferCommand command(byte[] body) {
        TransferRequest request = parse(body);
        if (request.amount() == null) {
            throw new MissingAmountException();
        }
        return new InternalTransferCommand(
                parseAccountId(request.sourceAccountId(), AccountNotFoundException::new),
                parseAccountId(request.destinationAccountId(), DestinationAccountNotFoundException::new),
                Money.fromClientInput(request.amount(), request.currency()));
    }

    private TransferRequest parse(byte[] body) {
        try {
            TransferRequest request = json.readValue(body, TransferRequest.class);
            if (request == null) {
                throw new MalformedRequestBodyException();
            }
            return request;
        } catch (JacksonException malformed) {
            throw new MalformedRequestBodyException();
        }
    }

    private StoredResponse created(InternalTransfer transfer) {
        return new StoredResponse(201, "/v1/transfers/" + transfer.id().value(),
                json.writeValueAsString(TransferResponse.from(transfer)));
    }

    private static AccountId parseAccountId(String id, Supplier<RuntimeException> notFound) {
        return PathIds.parse(id).map(AccountId::new).orElseThrow(notFound);
    }
}
