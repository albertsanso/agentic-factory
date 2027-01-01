package dev.asf.governance.core;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Where the change of a work item came from: its intent and requester, the runs with their agent versions, models
 * and calls, the risk, the approvals, what people did, and the pull request with the merge. It holds no content of
 * conversations, tool calls, comments or findings. {@code plan} is null for work that was not split into tasks. {@code missing} names each link that should exist and does not.
 */
public record Provenance(
        WorkItemId workItemId,
        String repository,
        String project,
        String intent,
        String requester,
        Requirement requirement,
        Campaign campaign,
        String status,
        List<Run> runs,
        Plan plan,
        Risk risk,
        Approval approval,
        List<Gate> gates,
        List<Action> actions,
        Delivery delivery,
        Release release,
        List<Missing> missing,
        Issue issue) {

    /** The issue that asked for the work: the account of the tracker that set the label, and when. */
    public record Issue(String url, int number, String account, Instant labelledAt) {}

    /**
     * What the change implements: a piece of a version of the requirement {@code number} of the project, and the
     * iteration that started it, or null. Null for work that people asked for by itself.
     */
    public record Requirement(int number, int version, String slice, List<String> criteria, Integer iteration) {}

    /**
     * The campaign that the work belongs to: the digest of its brief, and who approved it by starting the campaign and
     * when. With {@code fromBrief} the brief stood for the specification.
     */
    public record Campaign(
            UUID id, String briefSha256, String approvedBy, Instant approvedAt, boolean fromBrief) {}


    public Provenance {
        runs = List.copyOf(runs);
        gates = List.copyOf(gates);
        actions = List.copyOf(actions);
        missing = List.copyOf(missing);
    }

    /** {@code runId} is the run that wrote the plan. The tasks are in its order. */
    public record Plan(RunId runId, List<Task> tasks) {

        public Plan {
            tasks = List.copyOf(tasks);
        }
    }

    /** {@code runs} are those that worked on the task, oldest first; {@code runs} of the provenance tells what each did. */
    public record Task(String id, String title, String state, List<RunId> runs) {

        public Task {
            runs = List.copyOf(runs);
        }
    }

    /**
     * {@code task} is the task of the plan that the run worked on, or null. With {@code resolvesConflict} it resolved the
     * conflict of the changes of that task with those of others.
     */
    public record Run(
            RunId runId,
            String stage,
            String agentRole,
            String agentVersion,
            String status,
            int attempts,
            Instant requestedAt,
            List<ModelCall> modelCalls,
            List<ToolCall> toolCalls,
            List<Artifact> artifacts,
            String task,
            boolean resolvesConflict) {

        public Run {
            modelCalls = List.copyOf(modelCalls);
            toolCalls = List.copyOf(toolCalls);
            artifacts = List.copyOf(artifacts);
        }
    }

    /**
     * {@code contentSha256} is that of the content as it was recorded, from the journal, null if there is none.
     * {@code contentDeleted} says that the content was recorded and is gone after its retention.
     */
    public record ModelCall(
            UUID callId,
            Instant answeredAt,
            List<String> models,
            String contentSha256,
            boolean contentStored,
            boolean contentDeleted) {}

    public record ToolCall(
            int attempt,
            String tool,
            Instant admittedAt,
            String decision,
            String reason,
            String outcome,
            String argumentsSha256,
            String resultSha256) {}

    public record Artifact(UUID id, String type, int version, int attempt, String sha256, long size, Instant createdAt) {}

    /**
     * The tier of the latest assessment, which can be null before the first one. {@code policyVersion} is null if it
     * is not known, for one from before policies had versions. {@code runId} is null if the change is that of the tasks of
     * a plan, which no single run made.
     */
    public record Risk(int tier, String policyVersion, RunId runId, Instant assessedAt) {}

    /**
     * About the change, not its specification. {@code NONE_YET} before the change was assessed, {@code NOT_NEEDED} when its tier opened no gate,
     * {@code PENDING} while a gate is open, {@code APPROVED} or {@code CHANGES_REQUESTED} after the decision of the
     * latest gate, and {@code WITHDRAWN} when it was withdrawn.
     */
    public record Approval(String state) {}

    /** {@code subject} is {@code CHANGE} or {@code SPECIFICATION}. */
    public record Gate(
            UUID gateId,
            String stage,
            String subject,
            int tier,
            List<String> requiredRoles,
            String status,
            Instant openedAt,
            List<Decision> decisions) {

        public Gate {
            requiredRoles = List.copyOf(requiredRoles);
            decisions = List.copyOf(decisions);
        }
    }

    /** Without the comment. {@code signed} says whether an approval was a signature. */
    public record Decision(String role, String approver, boolean approved, Instant decidedAt, boolean signed) {}

    /** What a person did, from the journal. {@code actorSource} is {@code API} or {@code GITHUB}. */
    public record Action(
            long seq,
            Instant at,
            String type,
            String actor,
            String actorSource,
            RunId runId,
            Map<String, String> detail) {

        public Action {
            detail = Map.copyOf(detail);
        }
    }

    /**
     * {@code mergedBy} and its source come from the journal, so they are null for work from before it, and for a
     * merge by the factory. {@code automatic} is what the factory's own merge rested on and its review, or null where
     * people merged.
     */
    public record Delivery(
            String status,
            Integer number,
            String url,
            String branch,
            String mergeCommit,
            String mergedBy,
            String mergedBySource,
            Automatic automatic) {}

    /**
     * A merge without a person. {@code review} is NOT_DRAWN, WAITING, PASSED or DEFECT, null before the merge was
     * recorded there; {@code reviewedBy} and {@code reviewedAt} are null until somebody decided.
     */
    public record Automatic(
            String head,
            Integer tier,
            String policyVersion,
            List<String> checks,
            String review,
            String reviewedBy,
            Instant reviewedAt) {}

    /**
     * The release that holds the change. {@code state} is {@code NOT_RELEASED} for merged work of a project with releases
     * that is in none yet, and then only that is known.
     */
    public record Release(
            String state, Integer number, String version, String digest, List<Decision> approvals,
            List<Deployment> deployments) {

        public Release {
            approvals = List.copyOf(approvals);
            deployments = List.copyOf(deployments);
        }
    }

    /** Of the repository of the change. {@code reportedBy} is null for one that the platform knows. */
    public record Deployment(String environment, Instant at, String reportedBy) {}

    /** {@code link} is one of JOURNAL, MODEL_CALLS, CONTENT_HASH, ARTIFACT and MERGED_BY. */
    public record Missing(String link, String reason, RunId runId) {}
}
