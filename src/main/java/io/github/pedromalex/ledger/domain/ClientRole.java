package io.github.pedromalex.ledger.domain;

/**
 * What a client may do. A client application moves money in its own accounts; an administrator
 * registers clients and never moves money (PRD #3, story 60), so a leaked admin key moves nothing.
 */
public enum ClientRole {
    ADMIN,
    CLIENT
}
