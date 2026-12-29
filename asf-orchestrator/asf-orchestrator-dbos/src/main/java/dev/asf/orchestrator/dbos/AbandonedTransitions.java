package dev.asf.orchestrator.dbos;

import dev.dbos.transact.DBOS;
import dev.dbos.transact.workflow.ListWorkflowsInput;
import dev.dbos.transact.workflow.WorkflowState;
import dev.dbos.transact.workflow.WorkflowStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Transitions whose workflow has been open for longer than any takes, because the replica that ran it is gone or hangs.
 * DBOS recovers a workflow only in a process with the executor ID of the lost one, when it starts. This class puts it
 * back into the queue that every replica polls, and gives it up after so many times.
 *
 * <p>A workflow that is taken over by mistake is safe: DBOS refuses every further checkpoint of the first execution,
 * and steps are idempotent.
 */
public class AbandonedTransitions {

    /** How often the workflow was taken over, and which one that says it of: a fork inherits the attributes. */
    static final String TAKEOVERS = "takeovers";

    static final String TAKEOVERS_OF = "takeoversOf";

    private static final System.Logger LOG = System.getLogger(AbandonedTransitions.class.getName());
    private static final int LIMIT = 500;

    private final DBOS dbos;
    private final String version;
    private final Duration abandonedAfter;
    private final int maxTakeovers;
    private final Clock clock;

    /** Those of other versions that the log has named already. */
    private final Set<String> named = new HashSet<>();

    /** {@code version} is the application version that this process runs, and the only one that it can finish. */
    public AbandonedTransitions(
            DBOS dbos, String version, Duration abandonedAfter, int maxTakeovers, Clock clock) {
        if (!abandonedAfter.isPositive()) {
            throw new IllegalArgumentException(
                    "asf.transitions.abandoned-after must be above zero: " + abandonedAfter);
        }
        if (maxTakeovers <= 0) {
            throw new IllegalArgumentException("asf.transitions.max-takeovers must be above zero: " + maxTakeovers);
        }
        this.dbos = dbos;
        this.version = version;
        this.abandonedAfter = abandonedAfter;
        this.maxTakeovers = maxTakeovers;
        this.clock = clock;
    }

    /** One pass over all that are open for too long. */
    public synchronized void takeOver() {
        var limit = clock.instant().minus(abandonedAfter);
        for (var workflow : open(limit, new ListWorkflowsInput().withApplicationVersion(version))) {
            takeOver(workflow);
        }
        nameOthers(limit);
    }

    /** Created before the limit, and, if it was taken over since, also claimed before it. */
    private List<WorkflowStatus> open(Instant limit, ListWorkflowsInput input) {
        return dbos
                .listWorkflows(input.withStatus(WorkflowState.PENDING)
                        .withEndTime(limit)
                        .withLoadInput(false)
                        .withLoadOutput(false)
                        .withLimit(LIMIT))
                .stream()
                .filter(workflow -> since(workflow).isBefore(limit))
                .toList();
    }

    /** Only a workflow that came from a queue has a start; one that an event started directly has none. */
    private static Instant since(WorkflowStatus workflow) {
        return workflow.startedAt() == null ? workflow.createdAt() : workflow.startedAt();
    }

    private void takeOver(WorkflowStatus workflow) {
        var id = workflow.workflowId();
        int takeovers = takeovers(workflow);
        if (takeovers >= maxTakeovers) {
            dbos.cancelWorkflow(id);
            LOG.log(
                    System.Logger.Level.ERROR,
                    "The transition {0} ({1}) was taken over {2} times and never ended, so it is given up. "
                            + "It is listed with the failed transitions, where it can be retried",
                    id,
                    workflow.workflowName(),
                    takeovers);
            return;
        }
        // Counted first: if this process stops in between, a takeover is lost and not the count. DBOS sets its own
        // count of recoveries back to 0 at each resume.
        dbos.updateWorkflowAttributes(id, Map.of(TAKEOVERS, takeovers + 1, TAKEOVERS_OF, id));
        dbos.resumeWorkflows(List.of(id));
        LOG.log(
                System.Logger.Level.WARNING,
                "The transition {0} ({1}) of executor {2} is open since {3} and is taken over (number {4})",
                id,
                workflow.workflowName(),
                workflow.executorId(),
                since(workflow),
                takeovers + 1);
    }

    static int takeovers(WorkflowStatus workflow) {
        var attributes = workflow.attributes();
        return attributes != null
                        && workflow.workflowId().equals(attributes.get(TAKEOVERS_OF))
                        && attributes.get(TAKEOVERS) instanceof Number takeovers
                ? takeovers.intValue()
                : 0;
    }

    /** This release has other steps, so it cannot finish them. Each is named once, and again after a restart. */
    private void nameOthers(Instant limit) {
        var others = open(limit, new ListWorkflowsInput()).stream()
                .filter(workflow -> !version.equals(workflow.appVersion()))
                .toList();
        named.retainAll(others.stream().map(WorkflowStatus::workflowId).toList());
        for (var workflow : others) {
            if (named.add(workflow.workflowId())) {
                LOG.log(
                        System.Logger.Level.WARNING,
                        "The transition {0} ({1}) is open since {2} and belongs to the workflow version {3}, "
                                + "which this release cannot finish",
                        workflow.workflowId(),
                        workflow.workflowName(),
                        since(workflow),
                        workflow.appVersion());
            }
        }
    }
}
