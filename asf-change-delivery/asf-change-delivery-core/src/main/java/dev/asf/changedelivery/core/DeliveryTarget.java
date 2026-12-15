package dev.asf.changedelivery.core;

/**
 * Where the work on one repository is delivered: {@code github} is {@code owner/name}; {@code base} is the branch
 * for the pull request, or null for the default branch of the repository.
 */
public record DeliveryTarget(String github, String base) {}
