package dev.asf.projectworkflow.core.domain.model;

import dev.asf.platform.kernel.WorkflowRef;
import java.time.Instant;
import java.util.Collections;
import java.util.Objects;
import java.util.SortedSet;
import java.util.TreeSet;

/**
 * The changes to the workflow {@code name} that are not published, one draft for each name, shared by the operators.
 * {@code base} is the version that it started from, whose result it keeps. {@code title} and {@code use} can be null,
 * {@code projects} are the keys of those to move when it is published, and {@code revision} counts the changes.
 */
public record WorkflowDraft(
        String name,
        WorkflowRef base,
        String title,
        String use,
        DraftContent content,
        SortedSet<String> projects,
        int revision,
        String changedBy,
        Instant changedAt) {

    public WorkflowDraft {
        Objects.requireNonNull(name, "name must not be null");
        Objects.requireNonNull(base, "base must not be null");
        Objects.requireNonNull(content, "content must not be null");
        projects = Collections.unmodifiableSortedSet(new TreeSet<>(projects));
    }
}
