package dev.asf.execution.api;

/**
 * What a sandbox is for: {@code SCAN} runs the image of the scanners, not that of the repository, and {@code PREVIEW}
 * has a way in to one application that runs in it.
 */
public enum SandboxPurpose {
    WORK,
    SCAN,
    PREVIEW
}
