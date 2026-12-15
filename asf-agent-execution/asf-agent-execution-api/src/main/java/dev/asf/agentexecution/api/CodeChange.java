package dev.asf.agentexecution.api;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** All changes a work item has made to its repository so far, as a Git patch against {@code baseCommit}. */
public record CodeChange(String baseCommit, String patch) {

    /** Identifies this change: the SHA-256 of its base commit and patch, as 64 hexadecimal digits. */
    public String digest() {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            digest.update(baseCommit.getBytes(StandardCharsets.UTF_8));
            // Keeps the two apart, as no commit holds it.
            digest.update((byte) 0);
            digest.update(patch.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }
}
