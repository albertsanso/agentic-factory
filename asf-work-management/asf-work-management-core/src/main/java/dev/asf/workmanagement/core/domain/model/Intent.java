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

    private Intent(UUID id, String channel, String requester, String repository, String text, Instant receivedAt) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.channel = required(channel, "channel");
        this.requester = required(requester, "requester");
        this.repository = required(repository, "repository");
        this.text = required(text, "text");
        this.receivedAt = Objects.requireNonNull(receivedAt, "receivedAt must not be null");
    }

    public static Intent createNew(String channel, String requester, String repository, String text, Instant receivedAt) {
        return new Intent(UUID.randomUUID(), channel, requester, repository, text, receivedAt);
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

    private static String required(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        return value;
    }
}
