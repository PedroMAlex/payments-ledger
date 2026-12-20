package io.github.pedromalex.archfixtures.compliant.adapters.out.persistence;

import io.github.pedromalex.archfixtures.compliant.domain.AccountRepository;
import io.github.pedromalex.archfixtures.compliant.domain.Money;
import jakarta.persistence.PersistenceStandIn;

public class JpaAccountRepository implements AccountRepository {

    private final PersistenceStandIn entityManager = new PersistenceStandIn();

    @Override
    public Money balanceOf(String accountId) {
        return new Money(entityManager.hashCode(), "BRL");
    }
}
