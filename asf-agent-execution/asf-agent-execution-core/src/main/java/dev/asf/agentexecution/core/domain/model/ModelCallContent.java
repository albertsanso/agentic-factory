package dev.asf.agentexecution.core.domain.model;

import dev.asf.platform.kernel.WorkItemId;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;

/**
 * What a model call said, for the transcript of its attempt. {@code body} is JSON that nobody here reads; it is
 * null if {@code omitted}, the reason, is set.
 */
public record ModelCallContent(WorkItemId workItemId, int attempt, int firstTurn, String omitted, String body) {

    public ModelCallContent {
        Objects.requireNonNull(workItemId, "workItemId must not be null");
        if (omitted == null && body == null) {
            throw new IllegalArgumentException("Content needs a body or the reason why it has none");
        }
    }

    public byte[] bytes() {
        return body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8);
    }

    /** Lets a later record prove the content after it is deleted. */
    public String sha256() {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes()));
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }
}
