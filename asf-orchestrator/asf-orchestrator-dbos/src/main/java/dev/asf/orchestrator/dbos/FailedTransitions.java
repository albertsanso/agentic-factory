package dev.asf.orchestrator.dbos;

import dev.dbos.transact.DBOS;
import dev.dbos.transact.workflow.ForkOptions;
import dev.dbos.transact.workflow.ListWorkflowsInput;
import dev.dbos.transact.workflow.WorkflowState;
import dev.dbos.transact.workflow.WorkflowStatus;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Transitions whose workflow ended in an error, or was given up by {@link AbandonedTransitions}, which alone cancels
 * workflows. The event that started it counts as delivered, so nothing repeats
 * the transition and the work item stays as it was until an operator retries it. DBOS keeps these workflows, so
 * those that failed before this class existed are among them.
 */
public class FailedTransitions {

    private static final System.Logger LOG = System.getLogger(FailedTransitions.class.getName());
    private static final int LIMIT = 500;

    private final DBOS dbos;
    private final String version;

    /** {@code version} is the application version that this process runs. */
    public FailedTransitions(DBOS dbos, String version) {
        this.dbos = dbos;
        this.version = version;
    }

    /** {@code id} names the workflow, {@code transition} what it was to do. */
    public record FailedTransition(String id, String transition, String workItemId, Instant failedAt, String error) {}

    public enum Retry {
        STARTED,
        UNKNOWN,
        NOT_FAILED
    }

    /** The oldest first, without those that were retried: a retry that fails is listed itself. */
    public List<FailedTransition> list() {
        var failed = new ListWorkflowsInput()
                .withStatus(
                        WorkflowState.ERROR,
                        WorkflowState.MAX_RECOVERY_ATTEMPTS_EXCEEDED,
                        WorkflowState.CANCELLED)
                .withWasForkedFrom(false)
                .withLoadInput(true)
                .withLoadOutput(true)
                .withLimit(LIMIT);
        return dbos.listWorkflows(failed).stream().map(FailedTransitions::view).toList();
    }

    /**
     * Runs the transition again, as a new workflow with the same arguments, so that it requests runs under the same
     * IDs. Commands are idempotent and ignore what is late, so this is safe for work that has moved on.
     */
    public Retry retry(String id, String operator) {
        var status = dbos.getWorkflowStatus(id);
        if (status.isEmpty()) {
            return Retry.UNKNOWN;
        }
        var workflow = status.get();
        if (!failed(workflow) || Boolean.TRUE.equals(workflow.wasForkedFrom())) {
            return Retry.NOT_FAILED;
        }
        int from = startStep(workflow);
        // Derived from the original, so that of two retries at the same time only one can be stored.
        dbos.forkWorkflow(
                id, from, new ForkOptions().withForkedWorkflowId(id + "-retry").withApplicationVersion(version));
        LOG.log(System.Logger.Level.INFO, "{0} retries the failed transition {1} from step {2}", operator, id, from);
        return Retry.STARTED;
    }

    /**
     * The step that failed, keeping what the steps before it decided. From the start if no step failed, as when a
     * stored result cannot be read, or if another version recorded the steps.
     */
    private int startStep(WorkflowStatus workflow) {
        if (!Objects.equals(workflow.appVersion(), version)) {
            return 0;
        }
        var steps = dbos.listWorkflowSteps(workflow.workflowId());
        return steps.isEmpty() || steps.getLast().error() == null ? 0 : steps.getLast().functionId();
    }

    private static boolean failed(WorkflowStatus workflow) {
        return workflow.status() == WorkflowState.ERROR
                || workflow.status() == WorkflowState.MAX_RECOVERY_ATTEMPTS_EXCEEDED
                || workflow.status() == WorkflowState.CANCELLED;
    }

    private static FailedTransition view(WorkflowStatus workflow) {
        var input = workflow.input();
        return new FailedTransition(
                workflow.workflowId(),
                workflow.workflowName(),
                input != null && input.length > 1 ? String.valueOf(input[1]) : null,
                workflow.updatedAt(),
                error(workflow));
    }

    private static String error(WorkflowStatus workflow) {
        if (workflow.status() == WorkflowState.CANCELLED) {
            return "Given up: it was taken over " + AbandonedTransitions.takeovers(workflow)
                    + " times and never ended";
        }
        return workflow.error() == null ? null : workflow.error().message();
    }
}
