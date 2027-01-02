package dev.asf.projectworkflow.api;

import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.Severity;
import dev.asf.platform.kernel.WorkflowRef;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * A workflow definition after inheritance and validation, ready for the orchestrator to interpret.
 * {@code feedbackTo} is the stage to which feedback from the pull request returns, or null for the first one.
 * {@code iterations} and {@code release} are null if the definition says nothing about them; the orchestrator does not
 * read them.
 */
public record CompiledWorkflow(
        String name,
        String version,
        List<Stage> stages,
        Result result,
        String feedbackTo,
        Iterations iterations,
        Release release) {

    /** The approver of a specification: the person who requested the work. */
    private static final String REQUESTER = "requester";

    /** What work that follows a workflow ends with. */
    public enum Result {
        CHANGE,
        REVIEW,
        DIAGNOSIS,
        INCIDENT
    }

    public CompiledWorkflow(
            String name, String version, List<Stage> stages, Result result, String feedbackTo, Iterations iterations) {
        this(name, version, stages, result, feedbackTo, iterations, null);
    }

    public CompiledWorkflow {
        Objects.requireNonNull(result, "result must not be null");
        stages = List.copyOf(stages);
        if (stages.isEmpty()) {
            throw new IllegalArgumentException("A workflow needs at least one stage");
        }
        var ids = new HashSet<String>();
        for (int i = 0; i < stages.size(); i++) {
            if (!ids.add(stages.get(i).id())) {
                throw new IllegalArgumentException("Stage '%s' is declared twice".formatted(stages.get(i).id()));
            }
            validateRework(stages.get(i), stages.subList(0, i));
            validateGate(stages.get(i), stages.subList(0, i));
            if (stages.get(i).exit() != null && stages.get(i).rework() == null) {
                throw new IllegalArgumentException(
                        "Stage '%s': exit criteria need a rework stage".formatted(stages.get(i).id()));
            }
            if (result != Result.CHANGE
                    && (stages.get(i).rework() != null || stages.get(i).gate() != null)) {
                throw new IllegalArgumentException("Stage '%s': a review has no rework, exit criteria or gate"
                        .formatted(stages.get(i).id()));
            }
        }
        if (feedbackTo != null && result != Result.CHANGE) {
            throw new IllegalArgumentException("A review gets no feedback to return");
        }
        if (feedbackTo != null && !ids.contains(feedbackTo)) {
            throw new IllegalArgumentException("Feedback cannot return to the unknown stage '%s'".formatted(feedbackTo));
        }
    }

    /** A workflow that says nothing about iterations. */
    public CompiledWorkflow(String name, String version, List<Stage> stages, Result result, String feedbackTo) {
        this(name, version, stages, result, feedbackTo, null);
    }

    /** A workflow whose feedback returns to its first stage. */
    public CompiledWorkflow(String name, String version, List<Stage> stages, Result result) {
        this(name, version, stages, result, null);
    }

    /** A workflow that results in a change. */
    public CompiledWorkflow(String name, String version, List<Stage> stages) {
        this(name, version, stages, Result.CHANGE);
    }

    /** Where feedback from the pull request returns, with every stage and gate after it. */
    public Stage feedbackStage() {
        return stages.stream().filter(stage -> stage.id().equals(feedbackTo)).findFirst().orElseGet(stages::getFirst);
    }

    /** Whether its first stage writes a specification: only the gate after one is decided by the requester. */
    public boolean specifies() {
        var gate = stages.getFirst().gate();
        return gate != null && gate.approvers().containsKey(REQUESTER);
    }

    public WorkflowRef ref() {
        return new WorkflowRef(name, version);
    }

    private static void validateRework(Stage stage, List<Stage> earlier) {
        var rework = stage.rework();
        if (rework == null) {
            return;
        }
        if (earlier.stream().noneMatch(candidate -> candidate.id().equals(rework.stage()))) {
            throw new IllegalArgumentException(
                    "Stage '%s' can only return to an earlier stage, not to '%s'".formatted(stage.id(), rework.stage()));
        }
        if (rework.maxRounds() < 1) {
            throw new IllegalArgumentException("Stage '%s' needs at least one rework round".formatted(stage.id()));
        }
    }

    private static void validateGate(Stage stage, List<Stage> earlier) {
        var gate = stage.gate();
        if (gate == null) {
            return;
        }
        if (gate.approvers().isEmpty()) {
            throw new IllegalArgumentException("Stage '%s': a gate needs approvers".formatted(stage.id()));
        }
        if (!stage.id().equals(gate.returnTo())
                && earlier.stream().noneMatch(candidate -> candidate.id().equals(gate.returnTo()))) {
            throw new IllegalArgumentException(
                    "Stage '%s': requested changes cannot return to '%s'".formatted(stage.id(), gate.returnTo()));
        }
    }

    /**
     * {@code rework} is null if the stage has nothing to return to when it finds defects, {@code gate} if no
     * person decides after it, and {@code exit} if it has no criteria to meet. {@code tasks} is null for a stage that one
     * agent works on; with it, the stage first runs the tasks of the plan that the stage before it wrote.
     */
    public record Stage(String id, String agentRole, Rework rework, Gate gate, Exit exit, Tasks tasks) {

        public Stage(String id, String agentRole, Rework rework, Gate gate, Exit exit) {
            this(id, agentRole, rework, gate, exit, null);
        }

        public Stage(String id, String agentRole) {
            this(id, agentRole, null, null, null);
        }

        public Stage(String id, String agentRole, Rework rework) {
            this(id, agentRole, rework, null, null);
        }

        public Stage(String id, String agentRole, Rework rework, Gate gate) {
            this(id, agentRole, rework, gate, null);
        }
    }

    /**
     * What a stage must meet before the work goes on: the checks of the factory, the lowest severity of a finding
     * that holds the stage, and the minimum coverage of the changed files in percent, or null for none.
     * <p>
     * The checks are a list, each one once, as the orchestrator stores the workflow and reads it back on recovery: a
     * set of enums is written in a form that cannot be read.
     */
    public record Exit(List<QualityCheck> checks, Severity failOn, Integer minCoverage) {

        public Exit {
            checks = checks.stream().distinct().sorted().toList();
        }

        public Exit(Set<QualityCheck> checks, Severity failOn, Integer minCoverage) {
            this(List.copyOf(checks), failOn, minCoverage);
        }
    }

    /**
     * {@code approvers} holds each approver role with the lowest tier from which it is required; requested
     * changes return to {@code returnTo}. With {@code signature}, an approval counts only as a signature. It is never
     * null; it is a {@code Boolean} so that a workflow that was stored before it existed can still be read.
     */
    public record Gate(String returnTo, Map<String, RiskTier> approvers, Boolean signature) {

        public Gate {
            approvers = Map.copyOf(approvers);
            signature = Boolean.TRUE.equals(signature);
        }

        public Gate(String returnTo, Map<String, RiskTier> approvers) {
            this(returnTo, approvers, false);
        }

        /** The roles that must approve a change of this tier, in alphabetical order; empty if none. */
        public List<String> rolesAt(RiskTier tier) {
            return approvers.entrySet().stream()
                    .filter(entry -> tier.atLeast(entry.getValue()))
                    .map(Map.Entry::getKey)
                    .sorted()
                    .toList();
        }
    }

    /**
     * Whether projects that follow the workflow must work in iterations, and the approver roles that approve the scope of
     * one and a change of that scope, each by another person. With {@code signature}, they sign; it is never null.
     */
    public record Iterations(
            boolean required, List<String> scopeApprovers, List<String> changeApprovers, Boolean signature) {

        public Iterations {
            scopeApprovers = List.copyOf(scopeApprovers);
            changeApprovers = List.copyOf(changeApprovers);
            signature = Boolean.TRUE.equals(signature);
        }

        public Iterations(boolean required, List<String> scopeApprovers, List<String> changeApprovers) {
            this(required, scopeApprovers, changeApprovers, false);
        }
    }

    /**
     * The approver roles that sign off a release, each by another person, whether they sign, and whether an audit pack is
     * made.
     */
    public record Release(List<String> approvers, boolean signature, boolean auditPack) {

        public Release {
            approvers = List.copyOf(approvers);
        }
    }

    /** At most {@code maxParallel} tasks of one work item run at the same time. */
    public record Tasks(int maxParallel) {}

    /** Where defects lead: back to {@code stage}, at most {@code maxRounds} times. */
    public record Rework(String stage, int maxRounds) {}
}
