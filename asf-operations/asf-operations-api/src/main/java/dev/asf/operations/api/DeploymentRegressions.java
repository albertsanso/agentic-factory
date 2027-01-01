package dev.asf.operations.api;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Read-only, for telling people of a regression. */
public interface DeploymentRegressions {

    /** {@code tell} is those of {@code users} who are on call in the project of the repository. */
    Optional<Regression> find(UUID checkId, Set<String> users);

    /** {@code signals} names each signal that regressed with its values before and after. */
    record Regression(
            String repository, String project, String commit, Instant deployedAt, List<String> signals,
            Set<String> tell) {

        public Regression {
            signals = List.copyOf(signals);
            tell = Set.copyOf(tell);
        }
    }
}
