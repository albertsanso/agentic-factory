package dev.asf.operations.core.domain.port;

import dev.asf.operations.core.domain.model.Incident;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

public interface IncidentRepository {

    /** The incident of this repository and fingerprint that is not closed. */
    Optional<Incident> findOpen(String repository, String fingerprint);

    Optional<Incident> find(UUID id);

    Optional<Incident> findByWorkItem(UUID workItemId);

    /** Those of these repositories, the newest first. */
    List<Incident> latest(Collection<String> repositories, int limit);

    /** Those of a repository that are being analysed. */
    List<Incident> analysing(String repository);

    /** Those with an agreed action whose recovery is not checked. */
    List<Incident> acting();

    /** Runs one at a time for each repository, in one transaction. */
    <T> T exclusively(String repository, Supplier<T> work);

    /**
     * As {@link #exclusively}, in a transaction of its own that is committed when this returns, also if the caller
     * runs in one that is rolled back, as the delivery of an event does.
     */
    <T> T durably(String repository, Supplier<T> work);

    /** False if there is an open one of the same repository and fingerprint, or one of the same ID, already. */
    boolean add(Incident incident);

    /** False if the stored incident changed since this one was read. */
    boolean update(Incident incident);
}
