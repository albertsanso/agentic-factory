package dev.asf.execution.api;

/**
 * {@code repository} is a name that the execution service knows, never a URL. {@code start} is the state to
 * begin with; null means the current head of the repository.
 */
public record SandboxSpec(SandboxId id, String repository, ChangeSet start) {}
