package dev.asf.workmanagement.core;

import dev.asf.platform.kernel.WorkflowRef;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The open work by stage, each work item in exactly one place. Pure. The places are those that the list of work items
 * can filter, so that each number leads to what it counts: work that is blocked or paused in delivery or in review has
 * kept its last stage, and is counted there.
 */
public record StageCounts(List<Row> rows) {

    public enum Place {
        /** Before the first stage. */
        NOT_STARTED,
        STAGE,
        /** The factory pushes the change and opens its pull request. */
        DELIVERY,
        /** People look at the pull request. */
        REVIEW
    }

    /** {@code stage} is null unless the place is a stage. */
    public record Row(Place place, String stage, int working, int waiting, int blocked, int paused) {

        private static Row empty(Place place, String stage) {
            return new Row(place, stage, 0, 0, 0, 0);
        }

        private Row plus(OpenCount found) {
            int count = found.count();
            return switch (found.status()) {
                case RECEIVED, IN_PROGRESS, DELIVERING -> new Row(place, stage, working + count, waiting, blocked, paused);
                case AWAITING_APPROVAL, IN_REVIEW -> new Row(place, stage, working, waiting + count, blocked, paused);
                case BLOCKED -> new Row(place, stage, working, waiting, blocked + count, paused);
                case PAUSED -> new Row(place, stage, working, waiting, blocked, paused + count);
                case DONE, CANCELLED -> throw new IllegalArgumentException("Not open: " + found.status());
            };
        }

        public int total() {
            return working + waiting + blocked + paused;
        }
    }

    public StageCounts {
        rows = List.copyOf(rows);
    }

    /**
     * {@code stagesOf} names the stages of a version in their order; none if the version is not known. Places without
     * open work are left out.
     */
    public static StageCounts of(List<OpenCount> open, Function<WorkflowRef, List<String>> stagesOf) {
        var notStarted = Row.empty(Place.NOT_STARTED, null);
        var delivery = Row.empty(Place.DELIVERY, null);
        var review = Row.empty(Place.REVIEW, null);
        var stages = new TreeMap<String, Row>();
        for (var found : open) {
            switch (found.status()) {
                case DELIVERING -> delivery = delivery.plus(found);
                case IN_REVIEW -> review = review.plus(found);
                default -> {
                    if (found.stage() == null) {
                        notStarted = notStarted.plus(found);
                    } else {
                        stages.put(
                                found.stage(),
                                stages.getOrDefault(found.stage(), Row.empty(Place.STAGE, found.stage())).plus(found));
                    }
                }
            }
        }
        var rows = new ArrayList<Row>();
        rows.add(notStarted);
        for (var stage : order(open, stagesOf)) {
            if (stages.containsKey(stage)) {
                rows.add(stages.remove(stage));
            }
        }
        // Those of a version that nobody knows any more.
        rows.addAll(stages.values());
        rows.add(delivery);
        rows.add(review);
        return new StageCounts(rows.stream().filter(row -> row.total() > 0).toList());
    }

    /**
     * That of the version that most open work follows. The others add their stages after the one that comes before them
     * there.
     */
    private static List<String> order(List<OpenCount> open, Function<WorkflowRef, List<String>> stagesOf) {
        Map<WorkflowRef, Integer> followed = new HashMap<>();
        open.forEach(found -> followed.merge(found.workflow(), found.count(), Integer::sum));
        var versions = followed.entrySet().stream()
                .sorted(Map.Entry.<WorkflowRef, Integer>comparingByValue(Comparator.reverseOrder())
                        .thenComparing(entry -> entry.getKey().toString()))
                .collect(Collectors.toMap(
                        Map.Entry::getKey, entry -> stagesOf.apply(entry.getKey()), (one, _) -> one, LinkedHashMap::new));
        var order = new ArrayList<String>();
        for (var stages : versions.values()) {
            int after = 0;
            for (var stage : stages) {
                if (!order.contains(stage)) {
                    order.add(after, stage);
                }
                after = order.indexOf(stage) + 1;
            }
        }
        return order;
    }

    /** The number of open work items. */
    public int open() {
        return rows.stream().mapToInt(Row::total).sum();
    }

    /** How many wait for a decision in the factory. What waits on the platform of the repository is not among them. */
    public int awaitingDecision() {
        return rows.stream().filter(row -> row.place() == Place.STAGE).mapToInt(Row::waiting).sum();
    }
}
