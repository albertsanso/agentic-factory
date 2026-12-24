package dev.asf.execution.api;

/**
 * {@code repository} is a name that the execution service knows, never a URL. {@code start} is the state to
 * begin with; null means the current head of the repository. {@code purpose} is {@code WORK} if absent.
 * {@code merge}, if not null, is merged into {@code start}, which must be there then and not be {@code threeWay}.
 * Conflicts stay in the files as markers, and {@link SandboxApi#conflicts} names the files.
 */
public record SandboxSpec(
        SandboxId id, String repository, ChangeSet start, SandboxPurpose purpose, SandboxMerge merge) {

    public SandboxSpec {
        purpose = purpose == null ? SandboxPurpose.WORK : purpose;
        if (merge != null && (start == null || start.threeWay() || purpose != SandboxPurpose.WORK)) {
            throw new IllegalArgumentException("A merge needs a plain change to start from, in a sandbox for work");
        }
    }

    public SandboxSpec(SandboxId id, String repository, ChangeSet start, SandboxPurpose purpose) {
        this(id, repository, start, purpose, null);
    }

    public SandboxSpec(SandboxId id, String repository, ChangeSet start) {
        this(id, repository, start, SandboxPurpose.WORK);
    }

    public SandboxSpec(SandboxId id, String repository, ChangeSet start, SandboxMerge merge) {
        this(id, repository, start, SandboxPurpose.WORK, merge);
    }
}
