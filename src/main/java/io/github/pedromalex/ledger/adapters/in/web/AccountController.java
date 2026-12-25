package io.github.pedromalex.ledger.adapters.in.web;

import io.github.pedromalex.ledger.application.GetAccountBalance;
import io.github.pedromalex.ledger.application.OpenAccount;
import io.github.pedromalex.ledger.application.OpenAccountCommand;
import io.github.pedromalex.ledger.domain.Account;
import io.github.pedromalex.ledger.domain.AccountId;
import io.github.pedromalex.ledger.domain.AccountNotFoundException;
import io.github.pedromalex.ledger.domain.Client;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * A client application's own accounts. Every route needs the client's API key; the caller comes first in
 * each method so that a request without a valid key is refused before its body or path is read (threat T4).
 * Opening an account moves no money, so it needs no Idempotency-Key (ADR-0004).
 */
@RestController
@RequestMapping("/v1/accounts")
class AccountController {

    private final OpenAccount openAccount;
    private final GetAccountBalance getAccountBalance;

    AccountController(OpenAccount openAccount, GetAccountBalance getAccountBalance) {
        this.openAccount = openAccount;
        this.getAccountBalance = getAccountBalance;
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

    private static AccountId parse(String id) {
        try {
            return new AccountId(UUID.fromString(id));
        } catch (IllegalArgumentException malformed) {
            throw new AccountNotFoundException();
        }
    }
}
