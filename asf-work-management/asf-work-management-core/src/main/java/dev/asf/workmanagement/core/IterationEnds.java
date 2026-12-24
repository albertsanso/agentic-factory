package dev.asf.workmanagement.core;

import dev.asf.workmanagement.core.domain.model.Iteration;
import dev.asf.workmanagement.core.domain.port.IterationRepository;
import dev.asf.workmanagement.core.domain.port.RequirementRepository;
import java.time.Clock;

/** Moves an iteration into review: work that runs goes on, and slices that wait no longer start. */
public class IterationEnds {

    private final IterationRepository iterations;
    private final RequirementRepository requirements;
    private final Clock clock;

    public IterationEnds(IterationRepository iterations, RequirementRepository requirements, Clock clock) {
        this.iterations = iterations;
        this.requirements = requirements;
        this.clock = clock;
    }

    /** In the transaction of the caller. {@code person} is null if its time is over. */
    public void end(Iteration iteration, String person) {
        iteration.end(person, clock.instant());
        iterations.save(iteration);
        requirements.all(iteration.project()).stream()
                .filter(requirement -> requirement.inForce() != null
                        && requirement.inForce().iteration() != null
                        && requirement.inForce().iteration() == iteration.number())
                .forEach(requirement -> {
                    requirement.release();
                    requirements.save(requirement);
                });
    }
}
