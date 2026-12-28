package dev.asf.channels.core.domain.model;

public enum MessageState {
    /** To be sent. It stays so until the chat system answered. */
    PENDING,
    SENT,
    /** The chat system refused it for good. */
    FAILED
}
