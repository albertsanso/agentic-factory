package dev.asf.preview.core.domain.port;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.preview.core.domain.model.Visit;
import java.time.Instant;
import java.util.Optional;

/** Tickets and cookies are stored as hashes only. */
public interface VisitRepository {

    /** A visit that waits to be entered with its ticket until {@code expires}. */
    void create(byte[] ticket, Visit visit, Instant expires);

    /**
     * Trades the ticket of a preview of this work item for the cookie: once, and before it expires. False otherwise.
     */
    boolean enter(byte[] ticket, WorkItemId workItemId, byte[] cookie, Instant now);

    Optional<Visit> find(byte[] cookie, WorkItemId workItemId);

    /** Whether this is the first time that the visit sees the generation; remembers it. */
    boolean firstSight(byte[] cookie, int generation);
}
