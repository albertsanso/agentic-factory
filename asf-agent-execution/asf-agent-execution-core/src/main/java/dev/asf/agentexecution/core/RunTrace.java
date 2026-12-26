package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.ContextPart;
import dev.asf.agentexecution.core.domain.model.EgressRequest;
import dev.asf.agentexecution.core.domain.model.ModelUsage;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunOutcome;
import dev.asf.agentexecution.core.domain.model.RunPurpose;
import dev.asf.agentexecution.core.domain.model.RunRecords;
import dev.asf.agentexecution.core.domain.model.RunStatus;
import dev.asf.agentexecution.core.domain.model.ToolCall;
import dev.asf.agentexecution.core.domain.model.ToolCallDecision;
import dev.asf.knowledge.api.ArtifactRecord;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.IntStream;

/**
 * What happened in a run, as its steps in order, attempt by attempt, with what it used. It is computed from what is
 * stored about the run and holds no content: no arguments, results or prompts, and of a result of the run only why it
 * failed. {@code contentExpired} says that the content of its transcript was deleted after the retention.
 *
 * <p>{@code workItemId} is set for a run that does the work of one, and {@code subjectId} otherwise: the ID that stands
 * in its place, of a trial, a proposal or the replay itself. {@code replayOf} is the run that a replay repeats.
 *
 * <p>{@code unknownAttempt} holds the steps of which nothing says to which attempt they belong.
 */
public record RunTrace(
        UUID runId,
        String purpose,
        String status,
        String agentRole,
        String agentVersion,
        String stage,
        String task,
        String repository,
        UUID workItemId,
        UUID subjectId,
        Instant requestedAt,
        Instant endedAt,
        String failureReason,
        String failureCause,
        boolean contentExpired,
        Totals totals,
        List<Attempt> attempts,
        List<Step> unknownAttempt,
        UUID replayOf,
        List<Replay> replays,
        String replayUnavailable) {

    /** A replay of this run. */
    public record Replay(UUID runId, String status, Instant requestedAt, String requestedBy) {}

    /** With the replays of the run, and why there can be no further one; null if there can. */
    public RunTrace withReplays(List<Replay> replays, String replayUnavailable) {
        return new RunTrace(
                runId, purpose, status, agentRole, agentVersion, stage, task, repository, workItemId, subjectId,
                requestedAt, endedAt, failureReason, failureCause, contentExpired, totals, attempts, unknownAttempt,
                replayOf, replays, replayUnavailable);
    }

    /** The order of the kinds is the order of steps at the same time. */
    public enum Kind {
        CONTEXT,
        MODEL,
        TOOL,
        POLICY,
        ARTIFACT
    }

    /**
     * {@code inputTokens} are all of the input, with what was written to the cache and read from it.
     * {@code durationMillis} adds up the attempts and is null if a time is missing; {@code cacheShare} is null without
     * input. {@code toolCalls} counts the denied ones too.
     */
    public record Totals(
            Long durationMillis,
            long inputTokens,
            long cacheWriteTokens,
            long cacheReadTokens,
            long outputTokens,
            Double cacheShare,
            BigDecimal costUsd,
            boolean costComplete,
            int modelCalls,
            int toolCalls,
            int deniedCalls) {}

    /**
     * {@code outcome} is how it ended: {@code LEASE_LOST} for all but the last, which follows the run.
     * {@code startKnown} is false if {@code startedAt} is that of its first step, or null without one.
     */
    public record Attempt(
            int attempt, Instant startedAt, boolean startKnown, Instant endedAt, String outcome, List<Step> steps) {}

    /**
     * One step. {@code offsetMillis} is the time since the start of its attempt. Of {@code model}, {@code tool},
     * {@code refusal}, {@code context} and {@code artifact}, the ones of its kind are set; a denied call has
     * {@code tool}, a refused request {@code refusal}.
     */
    public record Step(
            String id,
            Kind kind,
            Instant at,
            Long offsetMillis,
            String name,
            String outcome,
            Model model,
            Tool tool,
            Refusal refusal,
            Context context,
            Produced artifact) {}

    public record Model(
            List<String> models,
            long inputTokens,
            long cacheWriteTokens,
            long cacheReadTokens,
            long outputTokens,
            BigDecimal costUsd,
            boolean costComplete,
            boolean shortened) {}

    public record Tool(long argumentsSize, Long resultSize, Long durationMillis, String reason) {}

    /** {@code toolStepId} is the tool call that caused the request, if that is known. */
    public record Refusal(String host, int port, String reason, String toolStepId) {}

    public record Context(String commit, int estimatedTokens, List<Part> parts, String reason) {}

    public record Part(String path, int rank, long size, String sha256, String inclusion) {}

    public record Produced(String type, String schemaVersion, int version, String sha256, long size) {}

    private record Placed(Integer attempt, Step step) {}

    private static final Comparator<Step> ORDER =
            Comparator.comparing(Step::at).thenComparing(Step::kind).thenComparing(Step::id);

    public static RunTrace of(
            Run run, RunRecords records, List<ArtifactRecord> artifacts, boolean contentExpired, Instant now) {
        var placed = new ArrayList<Placed>();
        records.contextPacks().forEach(context -> placed.add(context(context)));
        records.modelCalls().forEach(call -> placed.add(model(call)));
        records.toolCalls().forEach(call -> placed.add(tool(call, run)));
        records.requests().stream()
                .filter(request -> request.decision().equals("REFUSED"))
                .forEach(request -> placed.add(refused(request)));
        // What a merge wrote names the run and no attempt of it, and is no step of the run.
        artifacts.stream()
                .filter(artifact -> artifact.attempt() > 0)
                .forEach(artifact -> placed.add(produced(artifact)));

        var attempts = IntStream.rangeClosed(1, run.attempt())
                .mapToObj(number -> attempt(number, run, records, placed))
                .toList();
        var unknown = placed.stream()
                .filter(step -> step.attempt() == null)
                .map(Placed::step)
                .sorted(ORDER)
                .toList();
        var task = run.task();
        var work = run.purpose() == RunPurpose.WORK;
        var failed = run.result() instanceof RunOutcome.Failed f ? f : null;
        return new RunTrace(
                run.id().value(),
                run.purpose().name(),
                run.status().name(),
                task.agentRole(),
                run.agentVersion().toString(),
                task.stage(),
                task.planTask(),
                task.repository(),
                work ? task.workItemId().value() : null,
                work ? null : task.workItemId().value(),
                records.requestedAt(),
                run.endedAt(),
                failed == null ? null : failed.reason(),
                failed == null ? null : failed.cause().name(),
                contentExpired,
                totals(run, records, attempts, now),
                attempts,
                unknown,
                run.replayOf() == null ? null : run.replayOf().value(),
                List.of(),
                null);
    }

    private static Attempt attempt(int number, Run run, RunRecords records, List<Placed> placed) {
        var times = records.attempts().stream()
                .filter(one -> one.attempt() == number)
                .findFirst()
                .orElse(new RunRecords.Attempt(number, null, null));
        var steps = placed.stream()
                .filter(step -> Objects.equals(step.attempt(), number))
                .map(Placed::step)
                .sorted(ORDER)
                .toList();
        var known = times.claimedAt() != null;
        var start = known ? times.claimedAt() : steps.isEmpty() ? null : steps.getFirst().at();
        var outcome = number < run.attempt() ? "LEASE_LOST" : run.status().name();
        return new Attempt(
                number,
                start,
                known,
                times.endedAt(),
                outcome,
                steps.stream().map(step -> offset(step, start)).toList());
    }

    private static Step offset(Step step, Instant start) {
        return new Step(
                step.id(),
                step.kind(),
                step.at(),
                Math.max(0, Duration.between(start, step.at()).toMillis()),
                step.name(),
                step.outcome(),
                step.model(),
                step.tool(),
                step.refusal(),
                step.context(),
                step.artifact());
    }

    private static Totals totals(Run run, RunRecords records, List<Attempt> attempts, Instant now) {
        Long duration = 0L;
        for (var attempt : attempts) {
            var running = attempt.attempt() == run.attempt() && run.status() == RunStatus.RUNNING;
            var end = running ? now : attempt.endedAt();
            if (!attempt.startKnown() || end == null) {
                duration = null;
                break;
            }
            duration += Math.max(0, Duration.between(attempt.startedAt(), end).toMillis());
        }
        var usages = records.modelCalls().stream().flatMap(call -> call.usages().stream()).toList();
        var sum = Sum.of(usages);
        var input = sum.input + sum.cacheWrite + sum.cacheRead;
        var denied = records.toolCalls().stream()
                .filter(call -> call.decision() == ToolCallDecision.DENIED)
                .count();
        return new Totals(
                duration,
                input,
                sum.cacheWrite,
                sum.cacheRead,
                sum.output,
                input == 0 ? null : (double) sum.cacheRead / input,
                sum.cost,
                sum.complete,
                records.modelCalls().size(),
                records.toolCalls().size(),
                (int) denied);
    }

    private static final class Sum {

        private long input;
        private long cacheWrite;
        private long cacheRead;
        private long output;
        private BigDecimal cost = BigDecimal.ZERO;
        private boolean complete = true;

        static Sum of(List<ModelUsage> usages) {
            var sum = new Sum();
            for (var usage : usages) {
                sum.input += usage.inputTokens();
                sum.cacheWrite += usage.cacheWrite5mTokens() + usage.cacheWrite1hTokens();
                sum.cacheRead += usage.cacheReadTokens();
                sum.output += usage.outputTokens();
                if (usage.costUsd() == null) {
                    sum.complete = false;
                } else {
                    sum.cost = sum.cost.add(usage.costUsd());
                }
            }
            return sum;
        }
    }

    private static Placed context(RunRecords.Context recorded) {
        var pack = recorded.pack();
        return new Placed(pack.attempt(), new Step(
                String.valueOf(pack.attempt()),
                Kind.CONTEXT,
                recorded.recordedAt(),
                null,
                "context",
                pack.reason() == null ? "GIVEN" : "NONE",
                null,
                null,
                null,
                new Context(
                        pack.commit(),
                        pack.estimatedTokens(),
                        pack.parts().stream().map(RunTrace::part).toList(),
                        pack.reason()),
                null));
    }

    private static Part part(ContextPart part) {
        return new Part(part.path(), part.rank(), part.size(), part.sha256(), part.inclusion().name());
    }

    private static Placed model(RunRecords.Call call) {
        var sum = Sum.of(call.usages());
        var models = call.usages().stream().map(ModelUsage::model).toList();
        return new Placed(call.attempt(), new Step(
                call.id().toString(),
                Kind.MODEL,
                call.answeredAt(),
                null,
                // The last one that attempted the call answered it.
                models.isEmpty() ? "model" : models.getLast(),
                call.shortened() ? "SHORTENED" : "ANSWERED",
                new Model(
                        models,
                        sum.input,
                        sum.cacheWrite,
                        sum.cacheRead,
                        sum.output,
                        sum.cost,
                        sum.complete,
                        call.shortened()),
                null,
                null,
                null,
                null));
    }

    private static Placed tool(ToolCall call, Run run) {
        var denied = call.decision() == ToolCallDecision.DENIED;
        var running = run.isHeldBy(call.attempt());
        var outcome = denied
                ? "DENIED"
                : call.outcome() != null ? call.outcome().name() : running ? "RUNNING" : "UNKNOWN";
        return new Placed(call.attempt(), new Step(
                call.id().toString(),
                denied ? Kind.POLICY : Kind.TOOL,
                call.admittedAt(),
                null,
                call.tool(),
                outcome,
                null,
                new Tool(
                        call.arguments().size(),
                        call.result() == null ? null : call.result().size(),
                        call.duration() == null ? null : call.duration().toMillis(),
                        call.reason()),
                null,
                null,
                null));
    }

    private static Placed refused(EgressRequest request) {
        return new Placed(request.attempt(), new Step(
                request.attempt() + ":" + request.sequence(),
                Kind.POLICY,
                request.time(),
                null,
                request.host() + ":" + request.port(),
                "REFUSED",
                null,
                null,
                new Refusal(
                        request.host(),
                        request.port(),
                        request.reason(),
                        request.toolCallId() == null ? null : request.toolCallId().toString()),
                null,
                null));
    }

    private static Placed produced(ArtifactRecord artifact) {
        return new Placed(artifact.attempt(), new Step(
                artifact.id().toString(),
                Kind.ARTIFACT,
                artifact.createdAt(),
                null,
                artifact.type(),
                "STORED",
                null,
                null,
                null,
                null,
                new Produced(
                        artifact.type(),
                        artifact.schemaVersion(),
                        artifact.version(),
                        artifact.sha256(),
                        artifact.size())));
    }
}
