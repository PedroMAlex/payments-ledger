package io.github.pedromalex.archfixtures.violations.cycle.domain.ledger;

import io.github.pedromalex.archfixtures.violations.cycle.domain.account.Account;

/** The other half of the cycle that breaks rule 5. */
public class Posting {

    private Account account;
}
