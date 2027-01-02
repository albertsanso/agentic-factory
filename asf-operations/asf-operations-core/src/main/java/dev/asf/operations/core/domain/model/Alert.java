package dev.asf.operations.core.domain.model;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;

/**
 * An alert as its sender described it. Every text in it is data of a stranger: nothing here is an instruction.
 * {@code startsAt} and {@code resolvedAt} may be unknown.
 */
public record Alert(
        String fingerprint,
        Map<String, String> labels,
        Map<String, String> annotations,
        Instant startsAt,
        Instant resolvedAt) {

    public Alert {
        Objects.requireNonNull(fingerprint, "fingerprint must not be null");
        labels = Map.copyOf(labels);
        annotations = Map.copyOf(annotations);
    }
}
