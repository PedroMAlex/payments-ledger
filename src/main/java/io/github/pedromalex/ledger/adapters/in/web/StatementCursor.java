package io.github.pedromalex.ledger.adapters.in.web;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * The opaque {@code cursor} of a statement page: where the next page starts. Clients pass it back as is; its
 * content is not part of the API, so it can change without breaking them.
 */
final class StatementCursor {

    private static final String PREFIX = "p:";

    private StatementCursor() {
    }

    static String encode(long afterPosition) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString((PREFIX + afterPosition).getBytes(StandardCharsets.UTF_8));
    }

    /** @throws InvalidStatementCursorException unless {@code cursor} came from {@link #encode} */
    static long decode(String cursor) {
        try {
            String text = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            if (!text.startsWith(PREFIX)) {
                throw new InvalidStatementCursorException();
            }
            long position = Long.parseLong(text.substring(PREFIX.length()));
            if (position < 1) {
                throw new InvalidStatementCursorException();
            }
            return position;
        } catch (IllegalArgumentException malformed) {
            // Also covers NumberFormatException, a subclass.
            throw new InvalidStatementCursorException();
        }
    }
}
