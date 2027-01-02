package dev.asf.workmanagement.core.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.albertsanso.commons.model.Entity;

/** What a requester asked for. It never changes; the work item it leads to has the lifecycle. */
public class Intent extends Entity {

    private final UUID id;
    private final String channel;
    private final String requester;
    private final String repository;
    private final String text;
    private final Instant receivedAt;
    private final String urgentReason;
    /** The issue that asked, and what it said without the text of the factory around it; both null otherwise. */
    private IssueLink issue;
    private String issueText;

    private Intent(UUID id, String channel, String requester, String repository, String text, Instant receivedAt,
            String urgentReason) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.channel = required(channel, "channel");
        this.requester = required(requester, "requester");
        this.repository = required(repository, "repository");
        this.text = required(text, "text");
        this.receivedAt = Objects.requireNonNull(receivedAt, "receivedAt must not be null");
        this.urgentReason = urgentReason == null || urgentReason.isBlank() ? null : urgentReason.strip();
    }

    public static Intent createNew(String channel, String requester, String repository, String text, Instant receivedAt) {
        return createNew(channel, requester, repository, text, receivedAt, null);
    }

    /** {@code urgentReason} says why the work cannot wait for the next iteration; null if nobody was asked. */
    public static Intent createNew(
            String channel, String requester, String repository, String text, Instant receivedAt, String urgentReason) {
        return new Intent(UUID.randomUUID(), channel, requester, repository, text, receivedAt, urgentReason);
    }

    /** The intent of a piece of a requirement, whose {@code id} follows from what it is for. */
    public static Intent ofRequirement(
            UUID id, String channel, String requester, String repository, String text, Instant receivedAt) {
        return new Intent(id, channel, requester, repository, text, receivedAt, null);
    }

    /** The intent of the analysis of an incident, which the factory starts. */
    public static Intent ofIncident(
            UUID id, String requester, String repository, String text, Instant receivedAt) {
        return new Intent(id, "incident", requester, repository, text, receivedAt, null);
    }

    /** The intent of a diagnosis that the factory started, whose {@code id} follows from what it is for. */
    public static Intent ofDiagnosis(
            UUID id, String channel, String requester, String repository, String text, Instant receivedAt) {
        return new Intent(id, channel, requester, repository, text, receivedAt, null);
    }

    /** The intent of the work of a campaign in one repository, whose {@code id} follows from both. */
    public static Intent ofCampaign(
            UUID id,
            String channel,
            String requester,
            String repository,
            String text,
            Instant receivedAt,
            String urgentReason) {
        return new Intent(id, channel, requester, repository, text, receivedAt, urgentReason);
    }

    /**
     * The intent that the label of an issue asks for, whose {@code id} follows from the label. {@code issueText} is
     * what the issue said, without what the factory added.
     */
    public static Intent ofIssue(
            UUID id,
            String requester,
            String repository,
            String text,
            String issueText,
            IssueLink issue,
            Instant receivedAt) {
        var intent = new Intent(id, "issue", requester, repository, text, receivedAt, null);
        intent.issue = Objects.requireNonNull(issue, "issue must not be null");
        intent.issueText = required(issueText, "issueText");
        return intent;
    }

    /** Null unless an issue asked for the work. */
    public IssueLink issue() {
        return issue;
    }

    public String issueText() {
        return issueText;
    }

    public UUID id() {
        return id;
    }

    public String channel() {
        return channel;
    }

    public String requester() {
        return requester;
    }

    public String repository() {
        return repository;
    }

    public String text() {
        return text;
    }

    public Instant receivedAt() {
        return receivedAt;
    }

    /** Null if the work did not need one and nobody gave one. */
    public String urgentReason() {
        return urgentReason;
    }

    private static String required(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        return value;
    }
}
