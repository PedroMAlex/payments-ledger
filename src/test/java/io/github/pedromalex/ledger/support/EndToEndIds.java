package io.github.pedromalex.ledger.support;

import java.security.SecureRandom;

/** Fresh endToEndIds in the Pix format (ADR-0008), so tests sharing one database never collide. */
public final class EndToEndIds {

    private static final String ALPHANUMERIC = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private EndToEndIds() {
    }

    public static String random() {
        StringBuilder id = new StringBuilder("E12345678202612281530");
        for (int i = 0; i < 11; i++) {
            id.append(ALPHANUMERIC.charAt(RANDOM.nextInt(ALPHANUMERIC.length())));
        }
        return id.toString();
    }
}
