package io.github.pedromalex.ledger.domain;

import java.util.regex.Pattern;

/**
 * Identifies a transfer from end to end across institutions, as in Pix (GLOSSARY.md, "endToEndId"). It is
 * the key that ties the ledger to the rail and to the settler's statement.
 */
public record EndToEndId(String value) {

    // ADR-0008: E + institution (8 digits) + UTC yyyyMMddHHmm + 11 alphanumerics, 32 in all.
    private static final Pattern FORMAT = Pattern.compile("E[0-9]{8}[0-9]{12}[A-Za-z0-9]{11}");

    public EndToEndId {
        if (value == null || !FORMAT.matcher(value).matches()) {
            throw new InvalidEndToEndIdException();
        }
    }

    /** @throws InvalidEndToEndIdException unless {@code value} has the Pix format */
    public static EndToEndId of(String value) {
        return new EndToEndId(value);
    }
}
