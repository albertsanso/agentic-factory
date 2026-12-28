package dev.asf.channels.persistence.notice;

import dev.asf.channels.core.domain.model.MessageKind;
import dev.asf.channels.core.domain.model.MessageState;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.time.Instant;

/** Row of {@code channels.message}. */
@Embeddable
class MessageJPA {

    @Column(name = "user_name", nullable = false)
    String user;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false)
    MessageKind kind;

    @Enumerated(EnumType.STRING)
    @Column(name = "state", nullable = false)
    MessageState state;

    @Column(name = "channel")
    String channel;

    @Column(name = "message_id")
    String messageId;

    @Column(name = "shown")
    String shown;

    @Column(name = "created_at", nullable = false)
    Instant createdAt;

    @Column(name = "sent_at")
    Instant sentAt;

    @Column(name = "attempts", nullable = false)
    int attempts;

    @Column(name = "not_before")
    Instant notBefore;
}
