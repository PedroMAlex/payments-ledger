package io.github.pedromalex.ledger.domain;

import java.security.MessageDigest;
import java.util.Objects;

/**
 * The one-time secret that creates the first administrator (PRD #3, story 57), so the service never
 * starts with a default credential. The operator configures it outside the database; it is spent by its
 * first successful use.
 */
public final class BootstrapToken {

    /** Short enough to type, long enough that guessing it is hopeless. */
    public static final int MIN_LENGTH = 32;

    private final String value;

    private BootstrapToken(String value) {
        this.value = value;
    }

    public static BootstrapToken of(String value) {
        Objects.requireNonNull(value, "value");
        if (value.length() < MIN_LENGTH || !value.equals(value.strip())) {
            // The value is left out of the message: messages end up in logs.
            throw new IllegalArgumentException(
                    "Bootstrap token must have at least " + MIN_LENGTH + " characters and no surrounding blanks");
        }
        return new BootstrapToken(value);
    }

    /**
     * Compares in constant time, so response timing reveals nothing of the token. Hashing first gives
     * both sides the same length, which {@link MessageDigest#isEqual} needs to stay constant time.
     */
    public boolean matches(String presented) {
        if (presented == null) {
            return false;
        }
        return MessageDigest.isEqual(Sha256.of(value), Sha256.of(presented));
    }

    @Override
    public String toString() {
        return "BootstrapToken[****]";
    }
}
