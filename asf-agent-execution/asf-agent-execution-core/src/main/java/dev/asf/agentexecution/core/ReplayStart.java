package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunRecords;
import dev.asf.agentexecution.core.domain.model.RunStart;
import dev.asf.knowledge.api.ArtifactRecord;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Where a replay starts: from what the repeated run started from. A run of a task stores it. A run of a stage took the
 * newest change set, or the head of the repository; a stage starts only after what it builds on is stored, so the newest
 * change set from before the run was requested is the one. Without one, the context pack names the commit.
 */
public final class ReplayStart {

    private ReplayStart() {}

    /**
     * @param changeSets every change set of the work item, oldest first
     * @return empty if nothing says from which commit the run started
     */
    public static Optional<RunStart> of(
            Run repeated, Instant requestedAt, List<ArtifactRecord> changeSets, List<RunRecords.Context> contexts) {
        if (repeated.task().start() != null) {
            return Optional.of(repeated.task().start());
        }
        return changeSets.stream()
                .filter(record -> record.createdAt().isBefore(requestedAt))
                .reduce((_, later) -> later)
                .map(record -> new RunStart(
                        record.attributes().get(StageReports.BASE_COMMIT),
                        record.id(),
                        record.sha256(),
                        null,
                        Boolean.parseBoolean(record.attributes().get(StageReports.THREE_WAY))))
                .or(() -> contexts.stream()
                        .map(RunRecords.Context::pack)
                        .filter(pack -> pack.commit() != null)
                        .max(Comparator.comparingInt(pack -> pack.attempt()))
                        .map(pack -> commit(pack.commit())))
                .or(() -> changeSets.stream()
                        .filter(record -> Objects.equals(record.runId(), repeated.id()) && record.attempt() > 0)
                        .map(record -> record.attributes().get(StageReports.BASE_COMMIT))
                        .filter(Objects::nonNull)
                        .findFirst()
                        .map(ReplayStart::commit));
    }

    private static RunStart commit(String commit) {
        return new RunStart(commit, null, null, null);
    }
}
