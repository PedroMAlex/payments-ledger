package io.github.pedromalex.ledger.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;

/**
 * SHA-256 of an operation and the exact bytes of its request body (ADR-0004 item 2). The operation is part
 * of it so that one key reused on another route counts as another body. Two bodies with the same meaning
 * but other spacing or field order are different requests: a retry resends the same bytes.
 */
public final class RequestFingerprint {

    private static final int SHA_256_LENGTH = 32;

    private final byte[] hash;

    private RequestFingerprint(byte[] hash) {
        this.hash = hash;
    }

    public static RequestFingerprint of(String operation, byte[] body) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(operation.getBytes(StandardCharsets.UTF_8));
            // A separator that UTF-8 text never contains, so no operation can run into the body.
            digest.update((byte) 0xFF);
            digest.update(body);
            return new RequestFingerprint(digest.digest());
        } catch (NoSuchAlgorithmException impossible) {
            // Every Java platform is required to provide SHA-256.
            throw new IllegalStateException(impossible);
        }
    }

    /** A fingerprint read back from storage. */
    public static RequestFingerprint fromHash(byte[] hash) {
        if (hash == null || hash.length != SHA_256_LENGTH) {
            throw new IllegalArgumentException("A request fingerprint is a SHA-256 hash of 32 bytes");
        }
        return new RequestFingerprint(hash.clone());
    }

    public byte[] hash() {
        return hash.clone();
    }

    @Override
    public boolean equals(Object other) {
        // Not a secret, so a constant-time comparison is not needed.
        return other instanceof RequestFingerprint fingerprint && Arrays.equals(hash, fingerprint.hash);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(hash);
    }
}
