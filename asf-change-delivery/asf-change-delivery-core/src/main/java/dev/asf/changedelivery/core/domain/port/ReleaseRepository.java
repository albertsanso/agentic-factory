package dev.asf.changedelivery.core.domain.port;

import dev.asf.changedelivery.core.domain.model.Release;
import java.util.List;
import java.util.Optional;

/** Every write also publishes the events that the release recorded, in the same transaction. */
public interface ReleaseRepository {

    Optional<Release> find(String project, int number);

    /** The releases of the project, the newest first. */
    List<Release> all(String project);

    /** The releases of every project that wait for their sign-off, the oldest first. */
    List<Release> inSignOff();

    /**
     * Stores a new release. False if the project has an open one, one that was not cancelled with its version, or one
     * with its number.
     */
    boolean insert(Release release);

    /** Stores a change. False if the stored release is not of the revision that this one was read with. */
    boolean update(Release release);

    /** The releases that were not cancelled and hold this repository, of any project. */
    List<Release> holding(String repository);

    /**
     * As {@link #update(Release)}, committed at once also inside a transaction of the caller. For what has happened
     * outside the factory and stays so whatever becomes of that transaction, and for a caller that reads the release
     * again in it.
     */
    boolean commit(Release release);

    /** As {@link #update(Release)}, and runs {@code alongside} in the same transaction if the change is stored. */
    boolean update(Release release, Runnable alongside);
}
