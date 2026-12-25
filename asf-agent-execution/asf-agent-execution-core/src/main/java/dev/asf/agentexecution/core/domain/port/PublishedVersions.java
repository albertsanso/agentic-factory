package dev.asf.agentexecution.core.domain.port;

import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.PublishedVersion;
import java.util.List;
import java.util.Optional;

/** The published versions with where they came from and whether a second person agreed. */
public interface PublishedVersions {

    Optional<PublishedVersion> find(String role, AgentVersionNumber number);

    /** Every version of the role, lowest first. */
    List<PublishedVersion> ofRole(String role);

    /** Every version, by role and then lowest first. */
    List<PublishedVersion> all();

    /**
     * Stores a version that a person published, and its events, in one transaction. Returns false, having stored
     * nothing, if the role has a version of that number.
     */
    boolean add(PublishedVersion version);

    /**
     * Stores that the version was approved or declined, and its events, in one transaction. Returns false, having stored
     * nothing, if that was decided before.
     */
    boolean decide(PublishedVersion version);
}
