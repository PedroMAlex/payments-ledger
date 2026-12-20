package io.github.pedromalex.archfixtures.compliant.adapters.in.web;

import io.github.pedromalex.archfixtures.compliant.application.GetBalance;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class BalanceController {

    private final GetBalance getBalance;

    public BalanceController(GetBalance getBalance) {
        this.getBalance = getBalance;
    }

    public long balance(String accountId) {
        return getBalance.of(accountId).amountMinor();
    }
}
