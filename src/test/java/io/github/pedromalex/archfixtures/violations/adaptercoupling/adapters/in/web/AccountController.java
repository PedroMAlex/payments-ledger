package io.github.pedromalex.archfixtures.violations.adaptercoupling.adapters.in.web;

import io.github.pedromalex.archfixtures.violations.adaptercoupling.adapters.out.persistence.AccountJpaRepository;

/** Breaks rule 4: a controller talks straight to a repository, skipping the use case. */
public class AccountController {

    private AccountJpaRepository repository;
}
