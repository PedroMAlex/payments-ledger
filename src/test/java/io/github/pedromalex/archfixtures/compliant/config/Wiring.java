package io.github.pedromalex.archfixtures.compliant.config;

import io.github.pedromalex.archfixtures.compliant.adapters.out.persistence.JpaAccountRepository;
import io.github.pedromalex.archfixtures.compliant.application.GetBalance;

public class Wiring {

    public GetBalance getBalance() {
        return new GetBalance(new JpaAccountRepository());
    }
}
