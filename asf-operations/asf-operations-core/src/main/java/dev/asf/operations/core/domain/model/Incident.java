package dev.asf.operations.core.domain.model;

import dev.asf.operations.core.domain.event.HotfixStartedEvent;
import dev.asf.operations.core.domain.event.IncidentClosedEvent;
import dev.asf.operations.core.domain.event.ActionNotStartedEvent;
import dev.asf.operations.core.domain.event.ActionRequestedEvent;
import dev.asf.operations.core.domain.event.ActionRefusedEvent;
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

    /** A report, or a new one after a person asked for changes. */
    public void reported(Report report, UUID run) {
        if (state != IncidentState.ANALYSING && state != IncidentState.REPORTED) {
            throw new IllegalStateException("The incident waits for no report");
        }
        state = IncidentState.REPORTED;
        analysis = analysis.withReport(report, run);
    }

    /** A work item without an analysis, at which a person decides about an action. */
    public void heldBy(UUID workItem) {
        analysis = analysis.withHolder(workItem);
    }

    /** An action that waits for a person; it takes the place of an earlier one. */
    public void propose(Proposal proposal) {
        if (state == IncidentState.ACTING || state == IncidentState.CLOSED) {
            throw new IllegalStateException("The incident takes no further action");
        }
        analysis = analysis.withProposal(proposal);
    }

    /** A person agreed: the action is to be started, once. */
    public void actionAgreed() {
        var proposal = analysis.proposal();
        if (proposal == null || proposal.requested()) {
            throw new IllegalStateException("No action waits for an agreement");
        }
        state = IncidentState.ACTING;
        analysis = analysis.withProposal(proposal.asRequested());
        publishEvent(new ActionRequestedEvent(this));
    }

    /** Before the platform is asked. */
    public void actionStarting(Instant now) {
        if (state != IncidentState.ACTING || analysis.execution() != null) {
            throw new IllegalStateException("The action is not to be started");
        }
        analysis = analysis.withExecution(ActionExecution.starting(now));
    }

    public void actionStarted() {
        analysis = analysis.withExecution(analysis.execution().ended(ActionExecution.State.STARTED, null));
    }

    /** The platform refused: nothing runs. */
    public void actionFailed(String why) {
        analysis = analysis.withExecution(analysis.execution().ended(ActionExecution.State.FAILED, why));
        publishEvent(new ActionNotStartedEvent(this));
    }

    /** Nobody knows whether it runs. It is never started again by itself. */
    public void actionOutcomeUnknown(String why) {
        analysis = analysis.withExecution(analysis.execution().ended(ActionExecution.State.UNKNOWN, why));
        publishEvent(new ActionNotStartedEvent(this));
    }

    /** Whether the signals are as before; the incident stays open either way. */
    public void recoveryChecked(ActionExecution.Recovery found, List<SignalResult> results, String why) {
        if (analysis.execution() == null || analysis.execution().recovery() != null) {
            throw new IllegalStateException("No recovery waits to be checked");
        }
        analysis = analysis.withExecution(analysis.execution().compared(found, results, why));
    }

    /** A person ends it; an alert of the same fingerprint opens another from then on. */
    public void close(String person) {
        if (state == IncidentState.CLOSED) {
            throw new IllegalStateException("The incident is closed already");
        }
        state = IncidentState.CLOSED;
        analysis = analysis.closed(person);
        publishEvent(new IncidentClosedEvent(this));
    }

    public void hotfixStarted(UUID workItem, String person) {
        analysis = analysis.withHotfix(workItem);
        publishEvent(new HotfixStartedEvent(this, workItem, person));
    }

    /** A report named an action that no approved runbook has. */
    public void actionRefused(String named) {
        publishEvent(new ActionRefusedEvent(this, named));
    }

    /** There is nothing more to wait for in the work item of the incident. */
    public void workDone() {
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
