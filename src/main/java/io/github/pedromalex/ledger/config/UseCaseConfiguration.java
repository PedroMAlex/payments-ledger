package io.github.pedromalex.ledger.config;

import io.github.pedromalex.ledger.application.GetAccountBalance;
import io.github.pedromalex.ledger.application.OpenAccount;
import io.github.pedromalex.ledger.domain.AccountRepository;
import io.github.pedromalex.ledger.domain.LedgerTransactionRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Builds the use cases from their ports, so application code needs no Spring annotation (ADR-0005). */
@Configuration
class UseCaseConfiguration {

    @Bean
    OpenAccount openAccount(AccountRepository accounts) {
        return new OpenAccount(accounts);
    }

    @Bean
    GetAccountBalance getAccountBalance(AccountRepository accounts, LedgerTransactionRepository ledger) {
        return new GetAccountBalance(accounts, ledger);
    }
}
