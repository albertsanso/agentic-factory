package dev.asf.changedelivery.core.domain.port;

import dev.asf.changedelivery.core.domain.model.ReleaseDraft;
import java.util.Optional;
import java.util.UUID;

public interface ReleaseDraftRepository {

    Optional<ReleaseDraft> find(UUID id);

    /** The one that was asked for last for this release. */
    Optional<ReleaseDraft> latest(String project, int number);

    /** False if an agent drafts for this release already. */
    boolean insert(ReleaseDraft draft);

    /** Stores how it ended. False if it had ended before. */
    boolean end(ReleaseDraft draft);
}
