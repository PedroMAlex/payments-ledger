package io.github.pedromalex.ledger.adapters.out.rail;

import io.github.pedromalex.ledger.application.ReceiveDeposit;
import io.github.pedromalex.ledger.domain.AccountId;
import io.github.pedromalex.ledger.domain.AccountNotFoundException;
import io.github.pedromalex.ledger.domain.AmountAboveLimitException;
import io.github.pedromalex.ledger.domain.CurrencyMismatchException;
import io.github.pedromalex.ledger.domain.EndToEndId;
import io.github.pedromalex.ledger.domain.IncomingTransfer;
import io.github.pedromalex.ledger.domain.IncomingTransferNotFoundException;
import io.github.pedromalex.ledger.domain.InvalidEndToEndIdException;
import io.github.pedromalex.ledger.domain.Money;
import io.github.pedromalex.ledger.domain.NonPositiveAmountException;
import io.github.pedromalex.ledger.domain.UnsupportedCurrencyException;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The simulator's own door, outside {@code /v1}: it plays another institution sending a Pix to one of our
 * accounts, then notifies the ledger, as the real rail would (issue #16).
 *
 * <p>It creates money without any credential, so it exists only when {@code ledger.rail.simulator.enabled}
 * is true. The default is false; tests and demonstrations turn it on.
 */
@RestController
@RequestMapping("/simulator")
@ConditionalOnProperty(name = "ledger.rail.simulator.enabled", havingValue = "true")
class SimulatorController {

    private final SimulatedPaymentRail rail;
    private final ReceiveDeposit receiveDeposit;

    SimulatorController(SimulatedPaymentRail rail, ReceiveDeposit receiveDeposit) {
        this.rail = rail;
        this.receiveDeposit = receiveDeposit;
    }

    // The notification carries only the endToEndId: the ledger reads the rest from the rail itself.
    @PostMapping("/deposits")
    DepositResponse deposit(@RequestBody SimulatedDepositRequest request) {
        IncomingTransfer transfer = rail.bookIncoming(new IncomingTransfer(EndToEndId.of(request.endToEndId()),
                accountId(request.accountId()), Money.fromClientInput(amount(request.amount()), request.currency())));
        try {
            return DepositResponse.from(receiveDeposit.receive(transfer.endToEndId()));
        } catch (RuntimeException refused) {
            // A transfer the ledger did not credit goes back to the sender, as a real rail would return it.
            // A repeat of one already credited never gets here: crediting it again succeeds.
            rail.returnToSender(transfer);
            throw refused;
        }
    }

    @ExceptionHandler({InvalidEndToEndIdException.class, MissingAmountException.class})
    ProblemDetail badRequest(RuntimeException exception) {
        return problem(HttpStatus.BAD_REQUEST, exception);
    }

    @ExceptionHandler({AccountNotFoundException.class, NonPositiveAmountException.class,
            AmountAboveLimitException.class, UnsupportedCurrencyException.class, CurrencyMismatchException.class,
            IncomingTransferNotFoundException.class})
    ProblemDetail unprocessable(RuntimeException exception) {
        return problem(HttpStatus.UNPROCESSABLE_CONTENT, exception);
    }

    @ExceptionHandler(EndToEndIdAlreadyUsedException.class)
    ProblemDetail conflict(EndToEndIdAlreadyUsedException exception) {
        return problem(HttpStatus.CONFLICT, exception);
    }

    // A malformed id answers like an unknown one.
    private static AccountId accountId(String id) {
        try {
            return new AccountId(UUID.fromString(String.valueOf(id)));
        } catch (IllegalArgumentException malformed) {
            throw new AccountNotFoundException();
        }
    }

    private static long amount(Long amount) {
        if (amount == null) {
            throw new MissingAmountException();
        }
        return amount;
    }

    private static ProblemDetail problem(HttpStatus status, RuntimeException exception) {
        return ProblemDetail.forStatusAndDetail(status, exception.getMessage());
    }

    private static final class MissingAmountException extends RuntimeException {
        MissingAmountException() {
            super("amount is required");
        }
    }
}
