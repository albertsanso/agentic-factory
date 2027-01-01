package dev.asf.changedelivery.core;

import java.util.List;

/**
 * Where the work on one repository is delivered: {@code github} is {@code owner/name}; {@code base} is the branch
 * for the pull request, or null for the default branch of the repository. {@code checks} names the checks that
 * count when the pull request is followed; none means that all of them count. With {@code watchBuilds} the factory
 * diagnoses the base branch when it breaks, and with {@code rerunBuilds} it runs failed jobs once again to tell a
 * flaky build from a broken one. A signed release is tagged with {@code tagPrefix} and its version, and
 * {@code production} names the environment whose deployments count, or is null.
 */
public record DeliveryTarget(
        String github,
        String base,
        List<String> checks,
        boolean watchBuilds,
        boolean rerunBuilds,
        String tagPrefix,
        String production,
        String mergeMethod) {

    /** How the factory merges where a repository names no method: a merge commit keeps the commits findable. */
    public static final String MERGE_METHOD = "merge";

    public DeliveryTarget(
            String github,
            String base,
            List<String> checks,
            boolean watchBuilds,
            boolean rerunBuilds,
            String tagPrefix,
            String production) {
        this(github, base, checks, watchBuilds, rerunBuilds, tagPrefix, production, MERGE_METHOD);
    }

    public DeliveryTarget {
        checks = List.copyOf(checks);
    }

    /** The prefix of tags where a repository names none. */
    public static final String TAG_PREFIX = "v";

    public DeliveryTarget(
            String github, String base, List<String> checks, boolean watchBuilds, boolean rerunBuilds) {
        this(github, base, checks, watchBuilds, rerunBuilds, TAG_PREFIX, null);
    }

    public DeliveryTarget(String github, String base, List<String> checks) {
        this(github, base, checks, false, false);
    }

    public DeliveryTarget(String github, String base) {
        this(github, base, List.of());
    }
}
