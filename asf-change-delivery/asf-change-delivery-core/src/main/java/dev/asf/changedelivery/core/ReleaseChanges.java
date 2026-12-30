package dev.asf.changedelivery.core;

import dev.asf.changedelivery.core.domain.model.ReleaseItem;
import dev.asf.changedelivery.core.domain.model.ReleaseRange;
import dev.asf.platform.kernel.WorkItemId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The list of changes of a release, computed by the factory: by requirement, then work without one, then changes from
 * outside. Nothing that an agent wrote about the release is part of it.
 */
public record ReleaseChanges(List<Requirement> requirements, List<Change> other, List<Outside> outside) {

    public ReleaseChanges {
        requirements = List.copyOf(requirements);
        other = List.copyOf(other);
        outside = List.copyOf(outside);
    }

    public record Requirement(int number, String title, List<Change> changes) {

        public Requirement {
            changes = List.copyOf(changes);
        }
    }

    public record Change(WorkItemId workItemId, String title, Integer pullRequest) {}

    /** A change from outside the factory, named by its pull request or, without one, by its commit. */
    public record Outside(String repository, String title, Integer pullRequest, String commit) {}

    public static ReleaseChanges of(List<ReleaseRange> ranges, List<ReleaseItem> items) {
        var read = ranges.stream().filter(range -> range.contents() != null).toList();
        var numbers = read.stream()
                .flatMap(range -> range.contents().work().stream())
                .collect(java.util.stream.Collectors.toMap(
                        work -> work.workItemId(), work -> work.pullRequest(), (first, _) -> first));
        Map<Integer, String> titles = new TreeMap<>();
        Map<Integer, List<Change>> byRequirement = new TreeMap<>();
        var other = new ArrayList<Change>();
        for (var item : items) {
            var change = new Change(item.workItemId(), firstLine(item.title()), numbers.get(item.workItemId()));
            var requirement = item.requirement();
            if (requirement == null) {
                other.add(change);
            } else {
                titles.put(requirement.number(), firstLine(requirement.title()));
                byRequirement.computeIfAbsent(requirement.number(), _ -> new ArrayList<>()).add(change);
            }
        }
        var outside = read.stream()
                .flatMap(range -> range.contents().outside().stream()
                        .map(one -> new Outside(
                                range.repository(), firstLine(one.title()), one.pullRequest(), one.commit())))
                .toList();
        return new ReleaseChanges(
                byRequirement.entrySet().stream()
                        .map(entry -> new Requirement(entry.getKey(), titles.get(entry.getKey()), entry.getValue()))
                        .toList(),
                other,
                outside);
    }

    /** As plain text, which the notes of a release are until somebody writes them. */
    public String text() {
        var text = new StringBuilder();
        requirements.forEach(requirement -> section(
                text,
                "Requirement %d: %s".formatted(requirement.number(), requirement.title()),
                requirement.changes().stream().map(ReleaseChanges::line).toList()));
        section(text, requirements.isEmpty() ? "Changes" : "Other work", other.stream()
                .map(ReleaseChanges::line)
                .toList());
        section(text, "Changes from outside the factory", outside.stream()
                .map(one -> "- %s (%s)".formatted(
                        one.title(),
                        one.pullRequest() == null
                                ? "commit " + one.commit().substring(0, Math.min(12, one.commit().length()))
                                : "#" + one.pullRequest()))
                .toList());
        return text.toString().strip();
    }

    private static String line(Change change) {
        return change.pullRequest() == null
                ? "- " + change.title()
                : "- %s (#%d)".formatted(change.title(), change.pullRequest());
    }

    private static void section(StringBuilder text, String heading, List<String> lines) {
        if (!lines.isEmpty()) {
            text.append(heading).append('\n').append(String.join("\n", lines)).append("\n\n");
        }
    }

    static String firstLine(String text) {
        return text == null ? "" : text.strip().lines().findFirst().orElse("").strip();
    }
}
