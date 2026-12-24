package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.ScopeProposalDetails.Candidate;
import dev.asf.agentexecution.core.ScopeProposalDetails.Item;
import dev.asf.agentexecution.core.ScopeProposalDetails.Judged;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** What the schema of a proposal cannot say about it. */
final class ScopeProposalRules {

    static final int MAX_WORK_ITEMS = 10;
    private static final int MAX_TITLE = 200;
    private static final int MAX_DESCRIPTION = 10_000;

    /** As work management accepts it. */
    private static final Pattern ID = Pattern.compile("[A-Za-z][A-Za-z0-9._-]{0,19}");

    private ScopeProposalRules() {}

    /**
     * @param candidates the requirements that the agent was given, each of which it must judge
     * @return what is wrong with the proposal, or empty
     */
    static Optional<String> problem(ScopeProposalDetails proposal, List<Candidate> candidates) {
        var given = candidates.stream().collect(Collectors.toMap(Candidate::requirement, Function.identity()));
        var judged = new HashSet<Integer>();
        for (var one : proposal.requirements()) {
            var candidate = given.get(one.requirement());
            if (candidate == null) {
                return Optional.of(
                        "The proposal names requirement %d, which was not given".formatted(one.requirement()));
            }
            if (!judged.add(one.requirement())) {
                return Optional.of("The proposal judges requirement %d twice".formatted(one.requirement()));
            }
            if (one.reason().isBlank()) {
                return Optional.of(
                        "The proposal gives no reason for requirement %d".formatted(one.requirement()));
            }
            var problem = splitProblem(one, candidate);
            if (problem.isPresent()) {
                return problem.map(text -> "Requirement %d: %s".formatted(one.requirement(), text));
            }
        }
        var missing = candidates.stream()
                .map(Candidate::requirement)
                .filter(number -> !judged.contains(number))
                .map(String::valueOf)
                .toList();
        return missing.isEmpty()
                ? Optional.empty()
                : Optional.of("The proposal leaves out requirement " + String.join(", ", missing));
    }

    /** A split of one that was split already is not used, so nothing about it is wrong. */
    private static Optional<String> splitProblem(Judged judged, Candidate candidate) {
        if (!judged.servesGoal() || candidate.split()) {
            return Optional.empty();
        }
        var items = judged.workItems();
        if (items.isEmpty() || items.size() > MAX_WORK_ITEMS) {
            return Optional.of("it must be split into 1 to %d work items, not %d"
                    .formatted(MAX_WORK_ITEMS, items.size()));
        }
        var byId = new LinkedHashMap<String, Item>();
        for (var item : items) {
            if (!ID.matcher(item.id()).matches()) {
                return Optional.of("a work item has the ID '%s': an ID has a letter, and then up to 19 letters, digits, ., - and _"
                        .formatted(item.id()));
            }
            if (item.title().isBlank()
                    || item.title().length() > MAX_TITLE
                    || item.title().strip().lines().count() > 1) {
                return Optional.of("the work item %s needs a title of one line and at most %d characters"
                        .formatted(item.id(), MAX_TITLE));
            }
            if (item.description().length() > MAX_DESCRIPTION) {
                return Optional.of("the description of %s is too long".formatted(item.id()));
            }
            if (byId.put(item.id(), item) != null) {
                return Optional.of("two work items have the ID " + item.id());
            }
        }
        var served = new HashSet<String>();
        for (var item : items) {
            if (item.criteria().isEmpty()) {
                return Optional.of("the work item %s serves no criterion".formatted(item.id()));
            }
            for (var criterion : item.criteria()) {
                if (!candidate.criteria().contains(criterion)) {
                    return Optional.of("the work item %s serves %s, which is no criterion of it"
                            .formatted(item.id(), criterion));
                }
                served.add(criterion);
            }
            for (var other : item.dependsOn()) {
                if (!byId.containsKey(other)) {
                    return Optional.of("the work item %s depends on %s, which is none of it"
                            .formatted(item.id(), other));
                }
            }
        }
        var open = candidate.open().stream().filter(id -> !served.contains(id)).toList();
        if (!open.isEmpty()) {
            return Optional.of("no work item serves the criterion " + String.join(", ", open));
        }
        var circle = circle(items);
        return circle.isEmpty()
                ? Optional.empty()
                : Optional.of("work items depend on each other in a circle: " + String.join(", ", circle));
    }

    /** Those that never become ready when every ready one is done. */
    private static List<String> circle(List<Item> items) {
        var left = new ArrayList<>(items);
        var done = new HashSet<String>();
        while (true) {
            var ready = left.stream().filter(item -> done.containsAll(item.dependsOn())).toList();
            if (ready.isEmpty()) {
                return left.stream().map(Item::id).toList();
            }
            ready.forEach(item -> done.add(item.id()));
            left.removeAll(ready);
        }
    }
}
