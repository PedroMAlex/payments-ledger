package io.github.pedromalex.ledger.domain;

/** Thrown when a client application tries an administrator's operation. */
public class AdminRoleRequiredException extends RuntimeException {

    public AdminRoleRequiredException() {
        super("This operation is for administrators");
    }
}
