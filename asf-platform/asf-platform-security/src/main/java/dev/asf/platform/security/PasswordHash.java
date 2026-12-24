package dev.asf.platform.security;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.regex.Pattern;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * What is stored of a password: {@code pbkdf2-sha256:<iterations>:<salt>:<hash>}, both in hexadecimal digits, as
 * {@code scripts/identities.sh} writes it. People choose passwords that can be guessed, so unlike the hash of a random
 * token this one is slow on purpose. Never put it into a message: {@code toString} leaves it out.
 */
public final class PasswordHash {

    /** What the script uses. Fewer make guessing cheap, and many more would keep the process busy. */
    public static final int ITERATIONS = 600_000;

    private static final int LEAST_ITERATIONS = 100_000;
    private static final int MOST_ITERATIONS = 5_000_000;
    private static final Pattern FORM =
            Pattern.compile("pbkdf2-sha256:([1-9][0-9]{5,6}):((?:[0-9a-f]{2}){8,64}):([0-9a-f]{64})");

    /** That of no password, to take as long for a user that does not exist. */
    public static final PasswordHash OF_NOBODY =
            new PasswordHash(ITERATIONS, new byte[8], new byte[32]);

    private final int iterations;
    private final byte[] salt;
    private final byte[] hash;

    private PasswordHash(int iterations, byte[] salt, byte[] hash) {
        this.iterations = iterations;
        this.salt = salt;
        this.hash = hash;
    }

    /** Fails with a message that repeats nothing of {@code stored}, which could be a password. */
    public static PasswordHash parse(String stored) {
        var parts = FORM.matcher(stored);
        if (parts.matches()) {
            int iterations = Integer.parseInt(parts.group(1));
            if (iterations >= LEAST_ITERATIONS && iterations <= MOST_ITERATIONS) {
                return new PasswordHash(
                        iterations, HexFormat.of().parseHex(parts.group(2)), HexFormat.of().parseHex(parts.group(3)));
            }
        }
        throw new IllegalArgumentException("It is not a password hash of scripts/identities.sh set-password");
    }

    public boolean matches(String password) {
        // The derivation refuses an empty one, which nobody can have.
        if (password.isEmpty()) {
            return false;
        }
        var key = new PBEKeySpec(password.toCharArray(), salt, iterations, hash.length * 8);
        try {
            var derived = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(key).getEncoded();
            return MessageDigest.isEqual(derived, hash);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("This Java has no PBKDF2 with HMAC-SHA-256", e);
        } finally {
            key.clearPassword();
        }
    }

    @Override
    public String toString() {
        return "PasswordHash";
    }
}
