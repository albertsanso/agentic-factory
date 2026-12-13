package dev.asf.execution.core.domain.model;

/** {@code image} must contain Git, a POSIX shell, tar, and whatever the repository needs to build offline. */
public record Repository(String url, String image) {}
