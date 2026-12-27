package dev.asf.preview.core.domain.port;

import java.util.Optional;

/** Whether the session of the portal that a visit came from still stands. */
public interface VisitorSessions {

    /** The name of its user now, or empty once it ended. */
    Optional<String> userOf(String session);
}
