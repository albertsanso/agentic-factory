package dev.asf.operations.core.domain.model;

import dev.asf.operations.core.domain.event.IncidentOpenedEvent;
import dev.asf.operations.core.domain.event.IncidentPreparedEvent;
import dev.asf.operations.core.domain.event.IncidentReportedEvent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.albertsanso.commons.model.Entity;

/**
 * Something wrong in production, opened by an alert. A repository has at most one open incident for a fingerprint.
 */
public class Incident extends Entity {

    /** How many occurrences are kept: the first, and the latest ones. */
    private static final int KEPT = 20;

    private final UUID id;
    private final String repository;
    private final String fingerprint;
    private final Instant openedAt;
    private IncidentState state;
    private List<Alert> alerts;
    private int received;
    private final long version;
    private Analysis analysis;

    private Incident(
            UUID id,
            String repository,
            String fingerprint,
            Instant openedAt,
            IncidentState state,
            List<Alert> alerts,
            int received,
            long version,
            Analysis analysis) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.fingerprint = Objects.requireNonNull(fingerprint, "fingerprint must not be null");
        this.openedAt = Objects.requireNonNull(openedAt, "openedAt must not be null");
        this.state = Objects.requireNonNull(state, "state must not be null");
        this.alerts = List.copyOf(alerts);
        this.received = received;
        this.version = version;
        this.analysis = Objects.requireNonNull(analysis, "analysis must not be null");
    }

    public static Incident open(UUID id, String repository, Alert alert, Instant now) {
        var incident = new Incident(
                id, repository, alert.fingerprint(), now, IncidentState.OPEN, List.of(alert), 1, 0, Analysis.NONE);
        incident.publishEvent(new IncidentOpenedEvent(incident));
        return incident;
    }

    /** What a failed check of a deployment opens: it has no alerts, and the signals that got worse. */
    public static Incident ofRegression(UUID id, String repository, UUID check, List<String> signals, Instant now) {
        var incident = new Incident(
                id, repository, "check:" + check, now, IncidentState.OPEN, List.of(), 0, 0,
                Analysis.NONE.withSignals(signals));
        incident.publishEvent(new IncidentOpenedEvent(incident));
        return incident;
    }

    public static Incident createExisting(
            UUID id,
            String repository,
            String fingerprint,
            Instant openedAt,
            IncidentState state,
            List<Alert> alerts,
            int received,
            long version,
            Analysis analysis) {
        return new Incident(id, repository, fingerprint, openedAt, state, alerts, received, version, analysis);
    }

    /**
     * Adds an alert of this incident. One that has the start of an earlier one replaces it, which is how a resolved
     * alert marks the one that fired. Nothing closes the incident.
     */
    public void receive(Alert alert) {
        if (state == IncidentState.CLOSED) {
            throw new IllegalStateException("The incident is closed");
        }
        if (!alert.fingerprint().equals(fingerprint)) {
            throw new IllegalArgumentException("The alert is not of this incident");
        }
        var kept = new ArrayList<>(alerts);
        var same = -1;
        for (int i = 0; i < kept.size(); i++) {
            if (Objects.equals(kept.get(i).startsAt(), alert.startsAt())) {
                same = i;
            }
        }
        if (same >= 0) {
            kept.set(same, alert);
        } else {
            kept.add(alert);
            if (kept.size() > KEPT) {
                kept.remove(1);
            }
        }
        alerts = List.copyOf(kept);
        received++;
    }

    /** What was deployed before it, as far as it is known. */
    public void deployed(List<RecentChange> deployments) {
        analysis = analysis.withDeployments(deployments);
    }

    /** There is no analysis, and the incident says why. It stays open. */
    public void withoutAnalysis(String why) {
        analysis = analysis.withNote(why);
    }

    public void analysing(UUID workItem) {
        if (state != IncidentState.OPEN) {
            throw new IllegalStateException("The incident is analysed already");
        }
        state = IncidentState.ANALYSING;
        analysis = analysis.withWorkItem(workItem);
        publishEvent(new IncidentPreparedEvent(this));
    }

    public void reported(Report report, UUID run) {
        if (state != IncidentState.ANALYSING) {
            throw new IllegalStateException("The incident waits for no report");
        }
        state = IncidentState.REPORTED;
        analysis = analysis.withReport(report, run);
        publishEvent(new IncidentReportedEvent(this));
    }

    public Analysis analysis() {
        return analysis;
    }

    public UUID id() {
        return id;
    }

    public String repository() {
        return repository;
    }

    public String fingerprint() {
        return fingerprint;
    }

    public Instant openedAt() {
        return openedAt;
    }

    public IncidentState state() {
        return state;
    }

    public List<Alert> alerts() {
        return alerts;
    }

    /** How often an alert arrived for this incident. */
    public int received() {
        return received;
    }

    /** As stored, by which a change of somebody else is noticed. */
    public long version() {
        return version;
    }
}
