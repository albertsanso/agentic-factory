package dev.asf.workmanagement.core;

import dev.asf.workmanagement.core.domain.model.Commitment;
import dev.asf.workmanagement.core.domain.port.IterationRepository;
import dev.asf.workmanagement.core.domain.port.RequirementRepository;
import java.util.Set;
import java.util.stream.Collectors;

/** Reads the backlog of a project as it is now. */
public class Backlogs {

    private final RequirementRepository requirements;
    private final IterationRepository iterations;

    public Backlogs(RequirementRepository requirements, IterationRepository iterations) {
        this.requirements = requirements;
        this.iterations = iterations;
    }

    public Backlog of(String project) {
        return new Backlog(requirements.all(project), requirements.work(project), planned(project));
    }

    private Set<Integer> planned(String project) {
        return iterations.planned(project).stream()
                .flatMap(iteration -> iteration.commitments().stream())
                .map(Commitment::requirement)
                .collect(Collectors.toUnmodifiableSet());
    }
}
