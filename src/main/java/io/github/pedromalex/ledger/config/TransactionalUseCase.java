package io.github.pedromalex.ledger.config;

import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionManager;
import org.springframework.transaction.interceptor.MatchAlwaysTransactionAttributeSource;
import org.springframework.transaction.interceptor.RuleBasedTransactionAttribute;
import org.springframework.transaction.interceptor.TransactionInterceptor;

/**
 * Wraps a use case so that each call runs in one database transaction, without a Spring annotation in
 * {@code application} (ADR-0005, rule 2). Isolation is READ COMMITTED: correctness comes from explicit
 * locks, not from the isolation level (ADR-0003 item 4). Any runtime exception rolls everything back.
 */
final class TransactionalUseCase {

    private TransactionalUseCase() {
    }

    @SuppressWarnings("unchecked")
    static <T> T wrap(T useCase, TransactionManager transactions) {
        RuleBasedTransactionAttribute attribute = new RuleBasedTransactionAttribute();
        attribute.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
        attribute.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        MatchAlwaysTransactionAttributeSource source = new MatchAlwaysTransactionAttributeSource();
        source.setTransactionAttribute(attribute);

        // Use cases are plain classes without interfaces, so the proxy subclasses them.
        ProxyFactory proxy = new ProxyFactory(useCase);
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactions, source));
        return (T) proxy.getProxy();
    }
}
