package dev.asf.quality.core;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Names a finding by its check, rule, file and the text of its line, so that it survives moved lines but not another
 * value in the line.
 */
public final class Fingerprints {

    private Fingerprints() {}

    /** {@code line} has one character for each byte, as a patch is read; empty for a whole file. */
    public static String of(String check, String rule, String path, String line) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            for (var part : new String[] {check, rule, path}) {
                digest.update(part.getBytes(StandardCharsets.UTF_8));
                digest.update((byte) 0);
            }
            digest.update(line.getBytes(StandardCharsets.ISO_8859_1));
            return HexFormat.of().formatHex(digest.digest(), 0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }
}
