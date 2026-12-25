package io.github.pedromalex.ledger.domain;

/**
 * Thrown when an administrator tries an operation on accounts. Administrators never hold nor move money
 * (PRD #3, story 60), so a leaked admin key moves nothing.
 */
public class ClientRoleRequiredException extends RuntimeException {

    public ClientRoleRequiredException() {
        super("This operation is for client applications");
    }
}
