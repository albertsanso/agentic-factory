package dev.asf.workmanagement.core.domain.port;

import java.util.function.Supplier;

/**
 * Whatever changes the requirements or iterations of a project, or starts their work, happens here, one after the
 * other for each project. So nothing starts while an iteration ends, and no two changes together make a circle.
 */
public interface PlanningTransactions {

    /** Runs {@code work} in one transaction that holds a lock on the project. If it throws, nothing is stored. */
    <T> T inProject(String project, Supplier<T> work);
}
