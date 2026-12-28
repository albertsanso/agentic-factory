package dev.asf.execution.core.domain.model;

/** What a sandbox is for. */
public enum Purpose {
    /** An agent's work or a build, in the image of the repository. */
    WORK,
    /** The scans of the factory, in the image of the scanners. */
    SCAN,
    /** A running application that can be asked, in the image of the repository. */
    PREVIEW
}
