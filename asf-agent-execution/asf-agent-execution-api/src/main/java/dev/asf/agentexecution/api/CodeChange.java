package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.Patch;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * All changes a work item has made to its repository so far, as a Git patch against {@code baseCommit}. With
 * {@code threeWay}, the patch may conflict with {@code baseCommit}: a sandbox applies it with a three-way merge and
 * leaves the conflicts in the files. It is no part of the digest, which only names what a run collected.
 */
public record CodeChange(String baseCommit, Patch patch, boolean threeWay) {

    public CodeChange(String baseCommit, Patch patch) {
        this(baseCommit, patch, false);
    }

    /** Identifies this change: the SHA-256 of its base commit and patch, as 64 hexadecimal digits. */
    public String digest() {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            digest.update(baseCommit.getBytes(StandardCharsets.UTF_8));
            // Keeps the two apart, as no commit holds it.
            digest.update((byte) 0);
            digest.update(patch.bytes());
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }
}
