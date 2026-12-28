package dev.asf.channels.core.domain.model;

import java.time.Instant;

/**
 * What one person got, or is to get, about a notice. {@code ref}, {@code shown} and {@code sentAt} are null until the
 * chat system answered; {@code shown} is the fingerprint of what the message says now. {@code attempts} counts the
 * failures since the last success, and nothing is tried before {@code notBefore}, which may be null.
 */
public record Message(
        String user,
        MessageKind kind,
        MessageState state,
        ChatRef ref,
        String shown,
        Instant createdAt,
        Instant sentAt,
        int attempts,
        Instant notBefore) {

    static Message pending(String user, MessageKind kind, Instant now) {
        return new Message(user, kind, MessageState.PENDING, null, null, now, null, 0, null);
    }

    public boolean isFor(String otherUser, MessageKind otherKind) {
        return user.equals(otherUser) && kind == otherKind;
    }

    public boolean due(Instant now) {
        return notBefore == null || !now.isBefore(notBefore);
    }
}
