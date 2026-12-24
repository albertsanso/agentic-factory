package dev.asf.workmanagement.core;

import dev.asf.workmanagement.core.domain.model.Iteration;
import dev.asf.workmanagement.core.domain.port.IterationRepository;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** How far the active iterations are. It reads neither costs nor findings, so it is not their report. */
public class ActiveIterations {

    private final IterationRepository iterations;
    private final Backlogs backlogs;

    public ActiveIterations(IterationRepository iterations, Backlogs backlogs) {
        this.iterations = iterations;
        this.backlogs = backlogs;
    }

    /** Those of these projects, or of every one if none are given, the first to end first. */
    public List<Overview.ActiveIteration> of(Optional<Set<String>> projects) {
        return iterations.active().stream()
                .filter(iteration -> projects.isEmpty() || projects.get().contains(iteration.project()))
                .map(this::progress)
                .toList();
    }

    private Overview.ActiveIteration progress(Iteration iteration) {
        var backlog = backlogs.of(iteration.project());
        var entries = Scope.of(iteration, backlog).entries();
        return new Overview.ActiveIteration(
                iteration.project(),
                iteration.number(),
                iteration.goal(),
                iteration.endsAt(),
                entries.size(),
                (int) entries.stream()
                        .filter(entry -> IterationReports.finished(entry, backlog))
                        .count());
    }
}
