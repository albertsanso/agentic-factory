package dev.asf.projectworkflow.core.domain.model;

import java.util.List;

/**
 * How a version differs from the one that it is based on: each changed setting with its old and new value, and in words
 * each way in which it has less control. The settings hold names, tiers and numbers only.
 */
public record WorkflowDifference(List<SettingChange> changes, List<String> lessControl) {

    /** {@code from} is null for a setting that is new, and {@code to} for one that is gone. */
    public record SettingChange(String setting, String from, String to) {}

    public WorkflowDifference {
        changes = List.copyOf(changes);
        lessControl = List.copyOf(lessControl);
    }
}
