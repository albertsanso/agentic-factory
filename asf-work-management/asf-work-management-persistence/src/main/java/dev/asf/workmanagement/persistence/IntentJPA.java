package dev.asf.workmanagement.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Row of {@code work_management.intent}. */
@Entity
@Table(name = "intent", schema = "work_management")
class IntentJPA {

    @Id
    UUID id;

    @Column(name = "channel", nullable = false)
    String channel;

    @Column(name = "requester", nullable = false)
    String requester;

    @Column(name = "repository", nullable = false)
    String repository;

    @Column(name = "text", nullable = false)
    String text;

    @Column(name = "received_at", nullable = false)
    Instant receivedAt;
}
