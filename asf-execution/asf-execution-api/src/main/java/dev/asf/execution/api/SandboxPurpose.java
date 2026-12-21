package dev.asf.execution.api;

/** What a sandbox is for: {@code SCAN} runs the image of the scanners, not that of the repository. */
public enum SandboxPurpose {
    WORK,
    SCAN
}
