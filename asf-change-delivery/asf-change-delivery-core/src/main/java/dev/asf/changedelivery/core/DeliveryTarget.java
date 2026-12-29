package dev.asf.changedelivery.core;

import java.util.List;

/**
 * Where the work on one repository is delivered: {@code github} is {@code owner/name}; {@code base} is the branch
 * for the pull request, or null for the default branch of the repository. {@code checks} names the checks that
 * count when the pull request is followed; none means that all of them count. With {@code watchBuilds} the factory
 * diagnoses the base branch when it breaks, and with {@code rerunBuilds} it runs failed jobs once again to tell a
 * flaky build from a broken one.
 */
public record DeliveryTarget(
        String github, String base, List<String> checks, boolean watchBuilds, boolean rerunBuilds) {

    public DeliveryTarget {
        checks = List.copyOf(checks);
    }

    public DeliveryTarget(String github, String base, List<String> checks) {
        this(github, base, checks, false, false);
    }

    public DeliveryTarget(String github, String base) {
        this(github, base, List.of());
    }
}
