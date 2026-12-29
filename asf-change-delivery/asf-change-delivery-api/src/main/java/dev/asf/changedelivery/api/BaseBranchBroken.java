package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.DomainEvent;

/**
 * The watched base branch of {@code repository} broke at {@code commit}. {@code lastPassed} is the last commit that
 * passed, or null. Recorded once until a commit of the branch passes again.
 */
public record BaseBranchBroken(String repository, String branch, String commit, String lastPassed)
        implements DomainEvent {}
