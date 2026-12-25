package io.github.pedromalex.ledger.adapters.in.web;

import io.github.pedromalex.ledger.application.GetAccountBalance;
import io.github.pedromalex.ledger.application.GetAccountStatement;
import io.github.pedromalex.ledger.application.OpenAccount;
import io.github.pedromalex.ledger.application.OpenAccountCommand;
import io.github.pedromalex.ledger.application.StatementQuery;
import io.github.pedromalex.ledger.domain.Account;
import io.github.pedromalex.ledger.domain.AccountId;
import io.github.pedromalex.ledger.domain.AccountNotFoundException;
import io.github.pedromalex.ledger.domain.Client;
import io.github.pedromalex.ledger.domain.StatementPeriod;
import java.net.URI;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * A client application's own accounts. Every route needs the client's API key; the caller comes first in
 * each method so that a request without a valid key is refused before its body or path is read (threat T4).
 * Opening an account moves no money, so it needs no Idempotency-Key (ADR-0004).
 */
@RestController
@RequestMapping("/v1/accounts")
class AccountController {

    private static final int DEFAULT_PAGE_SIZE = 50;

    private final OpenAccount openAccount;
    private final GetAccountBalance getAccountBalance;
    private final GetAccountStatement getAccountStatement;

    AccountController(OpenAccount openAccount, GetAccountBalance getAccountBalance,
                      GetAccountStatement getAccountStatement) {
        this.openAccount = openAccount;
        this.getAccountBalance = getAccountBalance;
        this.getAccountStatement = getAccountStatement;
    }

    @PostMapping
    ResponseEntity<OpenedAccountResponse> open(Client caller, @RequestBody OpenAccountRequest request) {
        Account account = openAccount.open(caller,
                new OpenAccountCommand(request.holderName(), request.document(), request.currency()));
        return ResponseEntity.created(URI.create("/v1/accounts/" + account.id().value()))
                .body(OpenedAccountResponse.from(account));
    }

    // The id arrives as text so that a malformed one answers exactly like an unknown one (threat T4).
    @GetMapping("/{id}")
    AccountBalanceResponse balance(Client caller, @PathVariable String id) {
        return AccountBalanceResponse.from(getAccountBalance.of(caller, parse(id)));
    }

    /**
     * The postings of one of the caller's accounts, oldest first (issue #19). {@code from} (inclusive) and
     * {@code to} (exclusive) are ISO-8601 instants; {@code cursor} is the {@code nextCursor} of the previous page.
     * Parameters are checked before the account, so a malformed request gets the same 400 whoever owns it.
     */
    @GetMapping("/{id}/statement")
    StatementResponse statement(Client caller, @PathVariable String id,
                                @RequestParam(required = false) String from,
                                @RequestParam(required = false) String to,
                                @RequestParam(required = false) String cursor,
                                @RequestParam(required = false) String limit) {
        StatementQuery query = new StatementQuery(
                new StatementPeriod(instant("from", from), instant("to", to)),
                cursor == null ? 0 : StatementCursor.decode(cursor),
                pageSize(limit));
        return StatementResponse.from(getAccountStatement.of(caller, parse(id), query));
    }

    private static Instant instant(String name, String value) {
        if (value == null) {
            return null;
        }
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException malformed) {
            throw new InvalidQueryParameterException(name, "an ISO-8601 instant, such as 2026-12-01T00:00:00Z");
        }
    }

    private static int pageSize(String limit) {
        if (limit == null) {
            return DEFAULT_PAGE_SIZE;
        }
        try {
            return Integer.parseInt(limit);
        } catch (NumberFormatException malformed) {
            throw new InvalidQueryParameterException("limit", "an integer from 1 to " + StatementQuery.MAX_LIMIT);
        }
    }

    private static AccountId parse(String id) {
        return PathIds.parse(id).map(AccountId::new).orElseThrow(AccountNotFoundException::new);
    }
}
