package dev.asf.channels.core.domain.port;

import dev.asf.channels.core.domain.model.Notice;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

public interface NoticeRepository {

    /**
     * Stores the notice of an event: joins it into the one of the same {@link Notice#subject} if that one takes it, or
     * stores it as a new one. An event that was recorded before changes nothing.
     */
    void record(Notice notice, UUID eventId);

    Optional<Notice> find(UUID id);

    /** Loads, changes and stores the notice in one transaction, holding a lock on it. */
    void update(UUID id, Consumer<Notice> change);

    /** The unsettled notice that has waited longest and nobody else holds, now held until the lease is over. */
    Optional<UUID> claim(Instant now, Duration lease);

    void renew(UUID id, Instant until);

    /** Gives up the claim; the notice is looked at again from {@code next} on. */
    void release(UUID id, Instant next);

    /** Has the notice of this gate looked at again now. */
    void wake(UUID gateId, Instant now);
}
