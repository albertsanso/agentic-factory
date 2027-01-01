package dev.asf.issuetracking.core.domain.port;

import java.util.Optional;

public interface TrackerAccounts {

    /** The user of the factory whose account of the tracker has this login, compared without case. */
    Optional<String> userOf(String login);
}
