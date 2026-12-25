package io.github.pedromalex.ledger.domain;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * An API key in clear: {@code plk_} followed by 256 random bits in unpadded base64url.
 *
 * <p>The prefix makes a leaked key recognizable to secret scanners and to people reading a log. The
 * clear key exists only in memory, between being generated and being sent once to its owner, or between
 * arriving in a request and being hashed; only its {@link #hash()} is stored. {@link #toString()} never
 * shows it.
 */
public final class ApiKey {

    public static final String PREFIX = "plk_";

    private static final int RANDOM_BYTES = 32;
    // 32 bytes are 43 characters of unpadded base64url.
    private static final Pattern FORMAT = Pattern.compile(Pattern.quote(PREFIX) + "[A-Za-z0-9_-]{43}");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final String value;

    private ApiKey(String value) {
        this.value = value;
    }

    public static ApiKey generate() {
        byte[] bytes = new byte[RANDOM_BYTES];
        RANDOM.nextBytes(bytes);
        return new ApiKey(PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes));
    }

    /** Reads a key presented by a caller. Anything that is not a well-formed key is empty. */
    public static Optional<ApiKey> parse(String presented) {
        if (presented == null || !FORMAT.matcher(presented).matches()) {
            return Optional.empty();
        }
        return Optional.of(new ApiKey(presented));
    }

    public ApiKeyHash hash() {
        return new ApiKeyHash(HexFormat.of().formatHex(Sha256.of(value)));
    }

    /** The key in clear. Only the answer that issues the key may carry it; never log it. */
    public String reveal() {
        return value;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ApiKey that && value.equals(that.value);
    }

    @Override
    public int hashCode() {
        return Objects.hash(value);
    }

    @Override
    public String toString() {
        return PREFIX + "****";
    }
}
