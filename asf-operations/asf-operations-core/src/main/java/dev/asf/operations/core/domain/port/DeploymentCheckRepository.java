package dev.asf.operations.core.domain.port;

import dev.asf.operations.core.domain.model.DeploymentCheck;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DeploymentCheckRepository {

    /** False if the deployment has a check already. */
    boolean add(DeploymentCheck check);

    /** Stores the decision with what it publishes. False if it was decided meanwhile. */
    boolean decide(DeploymentCheck check);

    Optional<DeploymentCheck> find(UUID id);

    /** The IDs of those that are not decided, the oldest deployment first. */
    List<UUID> pending();

    /** Whether the repository has a check of a deployment after {@code after} and not after {@code until}. */
    boolean deployedBetween(String repository, Instant after, Instant until);

    /** The last ones of these repositories, the newest deployment first. */
    List<DeploymentCheck> latest(Collection<String> repositories, int limit);
}
