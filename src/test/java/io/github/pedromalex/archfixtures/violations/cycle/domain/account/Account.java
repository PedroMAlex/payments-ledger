package io.github.pedromalex.archfixtures.violations.cycle.domain.account;

import io.github.pedromalex.archfixtures.violations.cycle.domain.ledger.Posting;

/** Half of the cycle that breaks rule 5. */
public class Account {

    private Posting lastPosting;
}
