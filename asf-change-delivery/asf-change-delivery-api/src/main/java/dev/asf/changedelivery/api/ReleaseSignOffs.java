package dev.asf.changedelivery.api;

import java.time.Instant;
import java.util.Collection;
import java.util.Optional;
import java.util.Set;

/** Read-only, for those who tell people about releases that wait. */
public interface ReleaseSignOffs {

    /** Empty if there is no such release. */
    Optional<SignOff> find(String project, int number, Collection<String> users);

    /**
     * {@code waiting} says that the release waits for its sign-off; {@code submittedAt} is since when, and null without
     * it. {@code deciders} are those of the users asked about who can decide it now.
     */
    record SignOff(String version, boolean waiting, boolean needsSignature, Instant submittedAt, Set<String> deciders) {

        public SignOff {
            deciders = Set.copyOf(deciders);
        }
    }
}
