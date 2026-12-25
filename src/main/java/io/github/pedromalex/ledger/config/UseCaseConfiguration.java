package io.github.pedromalex.ledger.config;

import io.github.pedromalex.ledger.application.AuthenticateApiKey;
import io.github.pedromalex.ledger.application.BootstrapAdmin;
import io.github.pedromalex.ledger.application.CreditDeposit;
import io.github.pedromalex.ledger.application.GetAccountBalance;
import io.github.pedromalex.ledger.application.GetAccountStatement;
import io.github.pedromalex.ledger.application.GetClient;
import io.github.pedromalex.ledger.application.GetInternalTransfer;
import io.github.pedromalex.ledger.application.MakeInternalTransfer;
import io.github.pedromalex.ledger.application.OpenAccount;
import io.github.pedromalex.ledger.application.PurgeExpiredIdempotencyKeys;
import io.github.pedromalex.ledger.application.ReceiveDeposit;
import io.github.pedromalex.ledger.application.RegisterClient;
import io.github.pedromalex.ledger.application.RevokeApiKey;
import io.github.pedromalex.ledger.application.RunIdempotently;
import io.github.pedromalex.ledger.domain.AccountRepository;
import io.github.pedromalex.ledger.domain.ClientRepository;
import io.github.pedromalex.ledger.domain.DepositRepository;
import io.github.pedromalex.ledger.domain.IdempotencyKeyRepository;
import io.github.pedromalex.ledger.domain.LedgerTransactionRepository;
import io.github.pedromalex.ledger.domain.OperationLimit;
import io.github.pedromalex.ledger.domain.PaymentRail;
import io.github.pedromalex.ledger.domain.StatementRepository;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.TransactionManager;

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
    GetAccountStatement getAccountStatement(AccountRepository accounts, StatementRepository postings) {
        return new GetAccountStatement(accounts, postings);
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

    // Only the credit runs in a transaction: ReceiveDeposit asks the rail first, outside of it (ADR-0008).
    @Bean
    ReceiveDeposit receiveDeposit(PaymentRail rail, AccountRepository accounts, LedgerTransactionRepository ledger,
                                  DepositRepository deposits, TransactionManager transactions) {
        CreditDeposit credit = TransactionalUseCase.wrap(
                new CreditDeposit(accounts, ledger, deposits, OperationLimit.DEFAULT), transactions);
        return new ReceiveDeposit(rail, credit);
    }

    // The locks, the balance check and the postings share one transaction (ADR-0003 item 3).
    @Bean
    MakeInternalTransfer makeInternalTransfer(AccountRepository accounts, LedgerTransactionRepository ledger,
                                              TransactionManager transactions) {
        return TransactionalUseCase.wrap(new MakeInternalTransfer(accounts, ledger, OperationLimit.DEFAULT),
                transactions);
    }

    // The claim, the operation it runs and the recorded answer share one transaction (ADR-0004 item 3): the
    // operation's own transaction joins this one.
    @Bean
    RunIdempotently runIdempotently(IdempotencyKeyRepository keys, TransactionManager transactions) {
        return TransactionalUseCase.wrap(new RunIdempotently(keys, Clock.systemUTC()), transactions);
    }

    @Bean
    PurgeExpiredIdempotencyKeys purgeExpiredIdempotencyKeys(IdempotencyKeyRepository keys) {
        return new PurgeExpiredIdempotencyKeys(keys, Clock.systemUTC());
    }

    @Bean
    GetInternalTransfer getInternalTransfer(AccountRepository accounts, LedgerTransactionRepository ledger) {
        return new GetInternalTransfer(accounts, ledger);
    }

    @Bean
    AuthenticateApiKey authenticateApiKey(ClientRepository clients) {
        return new AuthenticateApiKey(clients);
    }
}
