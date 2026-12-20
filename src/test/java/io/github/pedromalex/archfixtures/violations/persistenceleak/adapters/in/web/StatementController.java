package io.github.pedromalex.archfixtures.violations.persistenceleak.adapters.in.web;

import jakarta.persistence.PersistenceStandIn;

/** Breaks rule 6: a controller uses JPA directly instead of going through a port. */
public class StatementController {

    private PersistenceStandIn entityManager;
}
