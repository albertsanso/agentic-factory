package dev.asf.workmanagement.core.domain.port;

import dev.asf.workmanagement.core.RequirementWork;
import dev.asf.workmanagement.core.UnplannedWork;
import dev.asf.workmanagement.core.domain.model.Requirement;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Every write also publishes the events that the requirement recorded. Write only in {@link PlanningTransactions}. */
public interface RequirementRepository {

    /** Each project counts for itself. A number is not used again. */
    int nextNumber(String project);

    void save(Requirement requirement);

    Optional<Requirement> find(String project, int number);

    /** By number. */
    List<Requirement> all(String project);

    /** The work items of a project that belong to no requirement and arrived in this time, oldest first. */
    List<UnplannedWork> unplanned(String project, Instant from, Instant until);

    /** The work items of the requirements of a project, in the order in which they were created. */
    List<RequirementWork> work(String project);
}
