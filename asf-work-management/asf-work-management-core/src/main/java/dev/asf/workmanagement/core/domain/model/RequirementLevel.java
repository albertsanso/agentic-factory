package dev.asf.workmanagement.core.domain.model;

/** Only a feature or a story gets work of its own; the status of an epic follows from those below it. */
public enum RequirementLevel {
    EPIC,
    FEATURE,
    STORY
}
