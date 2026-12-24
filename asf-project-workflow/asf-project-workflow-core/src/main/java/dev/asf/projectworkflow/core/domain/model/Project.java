package dev.asf.projectworkflow.core.domain.model;

import dev.asf.projectworkflow.core.domain.event.ProjectChangedEvent;
import dev.asf.projectworkflow.core.domain.event.ProjectSetUpEvent;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.albertsanso.commons.model.Entity;

/**
 * Aggregate root: the repositories, people and limits of one team, and the workflow version that its intents follow.
 * {@code revision} counts its changes, so that nobody overwrites what they have not seen.
 */
public class Project extends Entity {

    private final ProjectKey key;
    private ProjectSettings settings;
    private final int revision;

    private Project(ProjectKey key, ProjectSettings settings, int revision) {
        this.key = Objects.requireNonNull(key, "key must not be null");
        this.settings = Objects.requireNonNull(settings, "settings must not be null");
        this.revision = revision;
    }

    /** A project that did not exist before, set up by {@code actor}. */
    public static Project createNew(ProjectKey key, ProjectSettings settings, String actor) {
        if (key.isDefault()) {
            throw new IllegalArgumentException(
                    "'%s' is the project of everything that has no other one, and cannot be set up".formatted(key));
        }
        var project = new Project(key, settings, 1);
        project.publishEvent(ProjectSetUpEvent.of(key.value(), differences(null, settings), actor));
        return project;
    }

    /** A project loaded from storage: no events. */
    public static Project createExisting(ProjectKey key, ProjectSettings settings, int revision) {
        return new Project(key, settings, revision);
    }

    /** Applies to new work, and who may see and approve also to work that exists. The same settings change nothing. */
    public void change(ProjectSettings changed, String actor) {
        var differences = differences(settings, changed);
        if (!differences.isEmpty()) {
            settings = changed;
            publishEvent(ProjectChangedEvent.of(key.value(), differences, actor));
        }
    }

    public ProjectKey key() {
        return key;
    }

    public ProjectSettings settings() {
        return settings;
    }

    /** That of the stored project, also after a change that is not saved yet. */
    public int revision() {
        return revision;
    }

    private static List<ProjectChange> differences(ProjectSettings from, ProjectSettings to) {
        var before = from == null ? Map.<String, String>of() : described(from);
        var after = described(to);
        var changes = new ArrayList<ProjectChange>();
        for (var setting : List.of("name", "riskClass", "workflow", "repositories", "members", "approvers",
                "approvals", "workItemBudgetUsd", "runBudgetUsd", "iterations")) {
            if (!Objects.equals(before.get(setting), after.get(setting))) {
                changes.add(new ProjectChange(setting, before.get(setting), after.get(setting)));
            }
        }
        return changes;
    }

    /** Each setting in words, without those that say nothing. */
    private static Map<String, String> described(ProjectSettings settings) {
        var words = new java.util.HashMap<String, String>();
        words.put("name", settings.name());
        words.put("riskClass", settings.riskClass());
        words.put("workflow", settings.workflow().toString());
        words.put("repositories", String.join(", ", settings.repositories()));
        words.put("members", String.join(", ", settings.members()));
        words.put("approvers", settings.approvers().entrySet().stream()
                .map(entry -> entry.getKey() + ": " + String.join(", ", entry.getValue()))
                .collect(Collectors.joining("; ")));
        words.put("approvals", settings.approvals().entrySet().stream()
                .map(entry -> "%s from tier %d".formatted(entry.getKey(), entry.getValue().level()))
                .collect(Collectors.joining(", ")));
        words.put("workItemBudgetUsd", amount(settings.budget().workItemUsd()));
        words.put("runBudgetUsd", amount(settings.budget().runUsd()));
        words.put("iterations", settings.iterations() == null ? null : settings.iterations().toString());
        words.values().removeIf(value -> value == null || value.isEmpty());
        return words;
    }

    private static String amount(BigDecimal usd) {
        return usd == null ? null : usd.toPlainString();
    }
}
