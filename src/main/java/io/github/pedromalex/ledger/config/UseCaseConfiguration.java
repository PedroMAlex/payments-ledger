package io.github.pedromalex.ledger.config;

import io.github.pedromalex.ledger.application.AuthenticateApiKey;
import io.github.pedromalex.ledger.application.BootstrapAdmin;
import io.github.pedromalex.ledger.application.GetAccountBalance;
import io.github.pedromalex.ledger.application.GetClient;
import io.github.pedromalex.ledger.application.OpenAccount;
import io.github.pedromalex.ledger.application.RegisterClient;
import io.github.pedromalex.ledger.application.RevokeApiKey;
import io.github.pedromalex.ledger.domain.AccountRepository;
import io.github.pedromalex.ledger.domain.ClientRepository;
import org.springframework.beans.factory.annotation.Value;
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
    GetAccountBalance getAccountBalance(AccountRepository accounts) {
        return new GetAccountBalance(accounts);
    }

    @Bean
    BootstrapAdmin bootstrapAdmin(@Value("${ledger.bootstrap.token:}") String token,
                                  @Value("${ledger.bootstrap.token-path:}") String tokenPath,
                                  ClientRepository clients) {
        return new BootstrapAdmin(BootstrapTokenSource.load(token, tokenPath), clients);
    }

    @Bean
    RegisterClient registerClient(ClientRepository clients) {
        return new RegisterClient(clients);
    }

    @Bean
    GetClient getClient(ClientRepository clients) {
        return new GetClient(clients);
    }

    @Bean
    RevokeApiKey revokeApiKey(ClientRepository clients) {
        return new RevokeApiKey(clients);
    }

    @Bean
    AuthenticateApiKey authenticateApiKey(ClientRepository clients) {
        return new AuthenticateApiKey(clients);
    }
}
