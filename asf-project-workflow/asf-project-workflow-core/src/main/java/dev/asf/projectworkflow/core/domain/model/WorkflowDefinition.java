package dev.asf.projectworkflow.core.domain.model;

import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.Severity;
import dev.asf.platform.kernel.WorkflowRef;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

/**
 * One version of a workflow. It never changes: two definitions with the same content are equal, however
 * their files are written. {@code feedbackTo} is the stage to which feedback from the pull request returns, or null
 * if the definition names none; then it is the first one. {@code iterations} is null if it says nothing about them, as
 * every definition from before they existed: then projects choose freely and nobody approves a scope. {@code release} is
 * null if it says nothing about releases: then projects that follow it have none.
 */
public record WorkflowDefinition(
        WorkflowRef ref,
        List<Stage> stages,
        WorkflowResult result,
        String feedbackTo,
        IterationRules iterations,
        ReleaseRules release) {

    private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9]*(-[a-z0-9]+)*");
    private static final Pattern VERSION = Pattern.compile("(0|[1-9][0-9]*)(\\.(0|[1-9][0-9]*)){2}");

    public WorkflowDefinition {
        Objects.requireNonNull(ref, "ref must not be null");
        Objects.requireNonNull(result, "result must not be null");
        if (!NAME.matcher(ref.name()).matches()) {
            throw new IllegalArgumentException(
                    "The name '%s' must be lower-case words with hyphens".formatted(ref.name()));
        }
        if (!VERSION.matcher(ref.version()).matches()) {
            throw new IllegalArgumentException(
                    "The version '%s' must be three numbers, such as 1.0.0".formatted(ref.version()));
        }
        stages = List.copyOf(stages);
        if (stages.isEmpty()) {
            throw new IllegalArgumentException("A workflow needs at least one stage");
        }
        var earlier = new HashSet<String>();
        for (var stage : stages) {
            // First, so that the message says what a review cannot have, not what the setting itself lacks.
            if (result != WorkflowResult.CHANGE) {
                validateReviewStage(stage, result);
            }
            validate(stage, earlier);
            earlier.add(stage.id());
        }
        if ((result == WorkflowResult.DIAGNOSIS || result == WorkflowResult.INCIDENT) && stages.size() != 1) {
            throw new IllegalArgumentException("Stage '%s': a workflow that results in %s has one stage only"
                    .formatted(stages.get(1).id(), result == WorkflowResult.INCIDENT ? "an incident" : "a diagnosis"));
        }
        if (feedbackTo != null && result != WorkflowResult.CHANGE) {
            throw new IllegalArgumentException("'feedback-to': a workflow that results in a %s gets no feedback to return"
                    .formatted(result.text()));
        }
        if (feedbackTo != null && !earlier.contains(feedbackTo)) {
            throw new IllegalArgumentException("'feedback-to' names the unknown stage '%s'".formatted(feedbackTo));
        }
        validateTasks(stages, feedbackTo);
        validateIterations(iterations, stages, result);
        validateRelease(release, stages, result);
    }

    public WorkflowDefinition(
            WorkflowRef ref, List<Stage> stages, WorkflowResult result, String feedbackTo, IterationRules iterations) {
        this(ref, stages, result, feedbackTo, iterations, null);
    }

    public WorkflowDefinition(WorkflowRef ref, List<Stage> stages, WorkflowResult result, String feedbackTo) {
        this(ref, stages, result, feedbackTo, null, null);
    }

    public WorkflowDefinition(WorkflowRef ref, List<Stage> stages, WorkflowResult result) {
        this(ref, stages, result, null);
    }

    /** A definition that says nothing about its result. */
    public WorkflowDefinition(WorkflowRef ref, List<Stage> stages) {
        this(ref, stages, WorkflowResult.CHANGE);
    }

    /** Findings are the result of a review: nothing returns to an earlier stage, and nobody approves a change. */
    private static void validateReviewStage(Stage stage, WorkflowResult result) {
        var setting = stage.rework() != null ? "rework" : stage.exit() != null ? "exit"
                : stage.gate() != null ? "gate" : stage.tasks() != null ? "tasks" : null;
        if (setting != null) {
            throw new IllegalArgumentException("Stage '%s': a workflow that results in a %s cannot have '%s'"
                    .formatted(stage.id(), result.text(), setting));
        }
    }

    /** Orders versions of one workflow by their numbers, so that 1.10.0 is higher than 1.9.0. */
    public int compareVersion(WorkflowDefinition other) {
        return Arrays.compare(numbers(ref.version()), numbers(other.ref.version()));
    }

    private static BigInteger[] numbers(String version) {
        return Arrays.stream(version.split("\\.")).map(BigInteger::new).toArray(BigInteger[]::new);
    }

    private static void validate(Stage stage, Set<String> earlier) {
        if (stage.id() == null || !NAME.matcher(stage.id()).matches()) {
            throw new IllegalArgumentException(
                    "Stage '%s': the ID must be lower-case words with hyphens".formatted(stage.id()));
        }
        if (earlier.contains(stage.id())) {
            throw new IllegalArgumentException("Stage '%s' is declared twice".formatted(stage.id()));
        }
        if (stage.agentRole() == null || stage.agentRole().isBlank()) {
            throw new IllegalArgumentException("Stage '%s' needs an agent".formatted(stage.id()));
        }
        validateGate(stage, earlier);
        validateExit(stage);
        var rework = stage.rework();
        if (rework == null) {
            return;
        }
        if (!earlier.contains(rework.stage())) {
            throw new IllegalArgumentException("Stage '%s' can only return to an earlier stage, not to '%s'"
                    .formatted(stage.id(), rework.stage()));
        }
        if (rework.maxRounds() < 1) {
            throw new IllegalArgumentException("Stage '%s' needs at least one rework round".formatted(stage.id()));
        }
    }

    /**
     * What a definition alone can show about a stage with tasks; which agent writes a plan is known to the catalogue. Once
     * tasks have started, nothing returns to the plan or before it: a work item has one plan at most.
     */
    private static void validateTasks(List<Stage> stages, String feedbackTo) {
        var positions = IntStream.range(0, stages.size()).filter(i -> stages.get(i).tasks() != null).toArray();
        if (positions.length == 0) {
            return;
        }
        if (positions.length > 1) {
            throw new IllegalArgumentException("Stage '%s': only one stage can have 'tasks', and '%s' has them already"
                    .formatted(stages.get(positions[1]).id(), stages.get(positions[0]).id()));
        }
        var position = positions[0];
        var stage = stages.get(position);
        if (stage.tasks().maxParallel() < 1 || stage.tasks().maxParallel() > Tasks.MOST) {
            throw new IllegalArgumentException("Stage '%s': 'max-parallel' must be from 1 to %d, not %d"
                    .formatted(stage.id(), Tasks.MOST, stage.tasks().maxParallel()));
        }
        if (position == 0) {
            throw new IllegalArgumentException(
                    "Stage '%s': 'tasks' needs a stage before it that writes a plan".formatted(stage.id()));
        }
        if (position == stages.size() - 1) {
            throw new IllegalArgumentException(
                    "Stage '%s': 'tasks' needs a stage after it that verifies what the tasks come to together"
                            .formatted(stage.id()));
        }
        var before = stages.subList(0, position).stream().map(Stage::id).toList();
        for (var later : stages.subList(position, stages.size())) {
            if (later.rework() != null && before.contains(later.rework().stage())) {
                throw returnsToThePlan(later, later.rework().stage());
            }
            if (later.gate() != null && before.contains(later.gate().returnTo())) {
                throw returnsToThePlan(later, later.gate().returnTo());
            }
        }
        if (feedbackTo == null || before.contains(feedbackTo)) {
            throw new IllegalArgumentException(("'feedback-to' must name '%s' or a stage after it: once its tasks have "
                            + "started, nothing returns to the plan").formatted(stage.id()));
        }
    }

    private static IllegalArgumentException returnsToThePlan(Stage stage, String returnTo) {
        return new IllegalArgumentException(("Stage '%s' cannot return to '%s': once the tasks of a plan have started, "
                        + "nothing returns to it or before it").formatted(stage.id(), returnTo));
    }

    private static void validateExit(Stage stage) {
        var exit = stage.exit();
        if (exit == null) {
            return;
        }
        for (var check : exit.checks()) {
            if (QualityCheck.of(check).isEmpty()) {
                throw new IllegalArgumentException(
                        "Stage '%s': there is no check '%s'".formatted(stage.id(), check));
            }
        }
        if (Severity.of(exit.failOn()).isEmpty()) {
            throw new IllegalArgumentException(
                    "Stage '%s': 'fail-on' must be low, medium or high, not '%s'".formatted(stage.id(), exit.failOn()));
        }
        var coverage = exit.minCoverage();
        if (coverage != null && (coverage < 0 || coverage > 100)) {
            throw new IllegalArgumentException(
                    "Stage '%s': 'min-coverage' must be a percentage from 0 to 100".formatted(stage.id()));
        }
        if (stage.rework() == null) {
            throw new IllegalArgumentException(
                    "Stage '%s': 'exit' needs 'rework', as unmet criteria must lead somewhere".formatted(stage.id()));
        }
    }

    private static void validateIterations(IterationRules iterations, List<Stage> stages, WorkflowResult result) {
        if (iterations == null) {
            return;
        }
        if (result != WorkflowResult.CHANGE) {
            throw new IllegalArgumentException(
                    "'iterations': a workflow that results in a %s cannot have them".formatted(result.text()));
        }
        validateScopeRoles("scope-approvers", iterations.scopeApprovers());
        validateScopeRoles("change-approvers", iterations.changeApprovers());
        if (iterations.signature() && iterations.scopeApprovers().isEmpty()) {
            throw new IllegalArgumentException(
                    "'iterations': 'signature' needs 'scope-approvers', as nobody else would sign a scope");
        }
        if (iterations.required() && !specifies(stages)) {
            throw new IllegalArgumentException("'iterations': 'required' needs a stage that writes a specification, as "
                    + "nothing else would link the requirements of an iteration to tests");
        }
    }

    private static void validateRelease(ReleaseRules release, List<Stage> stages, WorkflowResult result) {
        if (release == null) {
            return;
        }
        if (result != WorkflowResult.CHANGE) {
            throw new IllegalArgumentException(
                    "'release': a workflow that results in a %s cannot have releases".formatted(result.text()));
        }
        if (release.approvers().isEmpty()) {
            throw new IllegalArgumentException("'release': 'approvers' needs at least one role");
        }
        for (var role : release.approvers()) {
            if (role.equals(Gate.REQUESTER)) {
                throw new IllegalArgumentException(
                        "'release': 'approvers' cannot name '%s', as nobody requests a release".formatted(role));
            }
            if (!NAME.matcher(role).matches()) {
                throw new IllegalArgumentException(
                        "'release': 'approvers' has the role '%s', which must be lower-case words with hyphens"
                                .formatted(role));
            }
        }
        if (!specifies(stages)) {
            throw new IllegalArgumentException("'release' needs a stage that writes a specification, as nothing else "
                    + "would say what the tests of a release must cover");
        }
    }

    private static void validateScopeRoles(String setting, List<String> roles) {
        for (var role : roles) {
            if (role.equals(Gate.REQUESTER)) {
                throw new IllegalArgumentException(
                        "'iterations': '%s' cannot name '%s', as nobody requests a scope".formatted(setting, role));
            }
            if (!NAME.matcher(role).matches()) {
                throw new IllegalArgumentException("'iterations': '%s' has the role '%s', which must be lower-case words"
                        .formatted(setting, role) + " with hyphens");
            }
        }
    }

    /** Whether its first stage writes a specification: only the gate after one is decided by the requester. */
    public boolean specifies() {
        return specifies(stages);
    }

    private static boolean specifies(List<Stage> stages) {
        return stages.getFirst().gate() != null && stages.getFirst().gate().asksRequester();
    }

    /** What a definition alone can show; whether the agent writes a specification is known to the catalogue. */
    private static void validateRequester(Stage stage, Set<String> earlier) {
        if (!earlier.isEmpty()) {
            throw new IllegalArgumentException(
                    "Stage '%s': only the gate of the first stage can have the approver '%s'"
                            .formatted(stage.id(), Gate.REQUESTER));
        }
        if (stage.gate().approvers().size() > 1) {
            throw new IllegalArgumentException("Stage '%s': '%s' must be the only approver of a gate"
                    .formatted(stage.id(), Gate.REQUESTER));
        }
        if (!stage.gate().approvers().get(Gate.REQUESTER).equals(RiskTier.LOWEST)) {
            throw new IllegalArgumentException("Stage '%s': the approver '%s' must be asked from tier 0"
                    .formatted(stage.id(), Gate.REQUESTER));
        }
    }

    private static void validateGate(Stage stage, Set<String> earlier) {
        var gate = stage.gate();
        if (gate == null) {
            return;
        }
        if (gate.approvers().isEmpty()) {
            throw new IllegalArgumentException("Stage '%s': a gate needs approvers".formatted(stage.id()));
        }
        for (var role : gate.approvers().keySet()) {
            if (!NAME.matcher(role).matches()) {
                throw new IllegalArgumentException("Stage '%s': the approver role '%s' must be lower-case words"
                        .formatted(stage.id(), role) + " with hyphens");
            }
        }
        if (gate.asksRequester()) {
            validateRequester(stage, earlier);
        }
        if (!stage.id().equals(gate.returnTo()) && !earlier.contains(gate.returnTo())) {
            throw new IllegalArgumentException(
                    "Stage '%s': requested changes can return to the stage itself or an earlier one, not to '%s'"
                            .formatted(stage.id(), gate.returnTo()));
        }
    }
}
