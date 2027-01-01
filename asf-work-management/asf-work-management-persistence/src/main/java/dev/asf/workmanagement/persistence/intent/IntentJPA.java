package dev.asf.workmanagement.persistence.intent;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Row of {@code work_management.intent}. */
@Entity
@Table(name = "intent", schema = "work_management")
public class IntentJPA {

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

    @Column(name = "urgent_reason")
    String urgentReason;

    /* The issue that asked for the work: all null for other work. */
    @Column(name = "issue_url")
    String issueUrl;

    @Column(name = "issue_number")
    Integer issueNumber;

    @Column(name = "issue_account")
    String issueAccount;

    @Column(name = "issue_labelled_at")
    Instant issueLabelledAt;

    /** What the issue said, without the text of the factory around it. */
    @Column(name = "issue_text")
    String issueText;
}
