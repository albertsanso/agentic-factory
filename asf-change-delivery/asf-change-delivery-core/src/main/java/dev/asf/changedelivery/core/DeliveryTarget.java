package dev.asf.changedelivery.core;

import java.util.List;

/**
 * Where the work on one repository is delivered: {@code github} is {@code owner/name}; {@code base} is the branch
 * for the pull request, or null for the default branch of the repository. {@code checks} names the checks that
 * count when the pull request is followed; none means that all of them count.
 */
public record DeliveryTarget(String github, String base, List<String> checks) {

    public DeliveryTarget {
        checks = List.copyOf(checks);
    }

    public DeliveryTarget(String github, String base) {
        this(github, base, List.of());
    }
}
