package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunPurpose;
import dev.asf.agentexecution.core.domain.model.RunRecords;
import dev.asf.agentexecution.core.domain.model.RunStart;
import dev.asf.agentexecution.core.domain.model.RunStatus;
import dev.asf.agentexecution.core.domain.port.PublishedVersions;
import dev.asf.agentexecution.core.domain.port.Replays;
import java.util.List;

/**
 * Whether a run can be replayed, and from where. The one rule: a trace says it, and a request for a replay asks it.
 */
public class Replayability {

    private final PublishedVersions versions;
    private final StageReports reports;
    private final Replays replays;

    public Replayability(PublishedVersions versions, StageReports reports, Replays replays) {
        this.versions = versions;
        this.reports = reports;
        this.replays = replays;
    }

    /** Either where a replay starts, or why there is none. */
    public sealed interface Answer {

        record Possible(RunStart start) implements Answer {}

        record Refused(String reason) implements Answer {}
    }

    /** {@code contexts} are those of the run. */
    public Answer of(Run run, List<RunRecords.Context> contexts) {
        if (run.status() == RunStatus.QUEUED || run.status() == RunStatus.RUNNING) {
            return refused("The run has not ended");
        }
        if (run.purpose() == RunPurpose.REPLAY) {
            return refused("A replay cannot be replayed: replay the run that it repeats");
        }
        if (run.purpose() != RunPurpose.WORK) {
            return refused("Only a run of work on a work item can be replayed");
        }
        var start = ReplayStart.of(
                run, replays.requestedAt(run.id()), reports.changeSets(run.task().workItemId()), contexts);
        if (start.isEmpty()) {
            return refused("It is not recorded from which commit the run started");
        }
        var version = versions.find(run.task().agentRole(), run.agentVersion());
        if (version.isEmpty()) {
            return refused("There is no published version %s@%s"
                    .formatted(run.task().agentRole(), run.agentVersion()));
        }
        var unusable = version.get().whyNotUsable();
        if (unusable.isPresent()) {
            return refused(unusable.get());
        }
        return replays.unfinishedOf(run.id())
                .map(other -> refused(stillGoing(other.value().toString())))
                .orElseGet(() -> new Answer.Possible(start.get()));
    }

    /** Why there is no second replay while one is waiting or running. */
    public static String stillGoing(String replay) {
        return "Replay " + replay + " of this run is still waiting or running";
    }

    private static Answer refused(String reason) {
        return new Answer.Refused(reason);
    }
}
