package dev.asf.execution.api;

/**
 * {@code repository} is a name that the execution service knows, never a URL. {@code start} is the state to
 * begin with; null means the current head of the repository. {@code purpose} is {@code WORK} if absent.
 */
public record SandboxSpec(SandboxId id, String repository, ChangeSet start, SandboxPurpose purpose) {

    public SandboxSpec {
        purpose = purpose == null ? SandboxPurpose.WORK : purpose;
    }

    public SandboxSpec(SandboxId id, String repository, ChangeSet start) {
        this(id, repository, start, SandboxPurpose.WORK);
    }
}
