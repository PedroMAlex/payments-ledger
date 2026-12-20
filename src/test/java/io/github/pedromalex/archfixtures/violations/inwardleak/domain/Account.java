package io.github.pedromalex.archfixtures.violations.inwardleak.domain;

import io.github.pedromalex.archfixtures.violations.inwardleak.adapters.out.persistence.AccountEntity;

/** Breaks rule 3: the domain reaches out to a persistence entity. */
public class Account {

    private AccountEntity entity;
}
