package io.github.pedromalex.archfixtures.compliant.domain;

public interface AccountRepository {

    Money balanceOf(String accountId);
}
