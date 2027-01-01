package dev.asf.workmanagement.core.domain.model;

import java.time.Instant;
import java.util.Objects;

/**
 * The issue of a tracker that asked for the work: its address and number, and the account of the tracker that set the
 * label, and when.
 */
public record IssueLink(String url, int number, String account, Instant labelledAt) {

    public IssueLink {
        Objects.requireNonNull(url, "url must not be null");
        Objects.requireNonNull(account, "account must not be null");
        Objects.requireNonNull(labelledAt, "labelledAt must not be null");
    }
}
