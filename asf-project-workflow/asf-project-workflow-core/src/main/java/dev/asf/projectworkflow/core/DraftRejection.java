package dev.asf.projectworkflow.core;

/** Why a draft of a project was not kept. */
public enum DraftRejection {
    /** The key can never be that of a project. */
    INVALID_KEY,
    TOO_LARGE,
    /** The project exists: there is nothing left to set up. */
    PROJECT_EXISTS
}
