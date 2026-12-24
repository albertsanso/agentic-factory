package dev.asf.workmanagement.core;

import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.core.domain.model.Capacity;
import dev.asf.workmanagement.core.domain.model.CarriedWork;
import dev.asf.workmanagement.core.domain.model.Commitment;
import dev.asf.workmanagement.core.domain.model.Iteration;
import dev.asf.workmanagement.core.domain.model.Requirement;
import dev.asf.workmanagement.core.domain.model.RequirementVersion;
import dev.asf.workmanagement.core.domain.model.Slice;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * What the commitments of an iteration come to: the work items that are left to do, what they use of the capacity, and
 * the digest that an approval names. Pure.
 */
public final class Scope {

    /** {@code slices} are all of the version, and {@code left} those whose work is not done, also if it runs already. */
    public record Entry(
            Commitment commitment,
            Requirement requirement,
            RequirementVersion version,
            List<Slice> slices,
            List<Slice> left) {}

    /** An estimate from the number of work items. */
    public record Use(int workItems, BigDecimal reviewHours, BigDecimal costUsd) {}

    public enum Resource {
        REVIEW_TIME,
        AGENT_BUDGET
    }

    /** {@code used} is more than {@code available}. */
    public record Excess(Resource resource, BigDecimal used, BigDecimal available) {}

    private static final BigDecimal MINUTES = BigDecimal.valueOf(60);

    private final Iteration iteration;
    private final List<Entry> entries;
    /** What the iteration has started or taken on, without what was cancelled. */
    private final List<RequirementWork> work;

    private Scope(Iteration iteration, List<Entry> entries, List<RequirementWork> work) {
        this.iteration = iteration;
        this.entries = List.copyOf(entries);
        this.work = List.copyOf(work);
    }

    public static Scope of(Iteration iteration, Backlog backlog) {
        return new Scope(
                iteration,
                iteration.commitments().stream().map(commitment -> entry(commitment, backlog)).toList(),
                work(iteration, backlog).stream().filter(item -> !item.cancelled()).toList());
    }

    /** What the iteration started, and what joined it from the one before. */
    static List<RequirementWork> work(Iteration iteration, Backlog backlog) {
        var carried = iteration.carriedWork().stream().map(CarriedWork::workItem).toList();
        return backlog.ordered().stream()
                .flatMap(requirement -> backlog.works(requirement.number()).all().stream())
                .filter(item -> Integer.valueOf(iteration.number()).equals(item.link().iteration())
                        || carried.contains(item.id()))
                .toList();
    }

    static Entry entry(Commitment commitment, Backlog backlog) {
        var requirement = RequirementRules.required(backlog, commitment.requirement());
        var version = requirement.version(commitment.version()).orElseThrow();
        var works = backlog.works(requirement.number());
        return new Entry(commitment, requirement, version, works.slices(version), works.left(version));
    }

    public List<Entry> entries() {
        return entries;
    }

    /**
     * Of its work items, whatever became of them but a cancellation, and of those that are still to start: what is done
     * has taken its share.
     */
    public Use use() {
        var toStart = entries.stream()
                .mapToInt(entry -> (int) entry.left().stream()
                        .filter(slice -> work.stream().noneMatch(item ->
                                item.link().requirement() == entry.requirement().number()
                                        && item.link().version() == entry.version().number()
                                        && item.link().slice().equals(slice.id())))
                        .count())
                .sum();
        return use(work.size() + toStart, iteration.capacity());
    }

    public static Use use(int workItems, Capacity capacity) {
        var count = BigDecimal.valueOf(workItems);
        return new Use(
                workItems,
                count.multiply(BigDecimal.valueOf(capacity.reviewMinutesPerWorkItem()))
                        .divide(MINUTES, 2, RoundingMode.HALF_UP),
                count.multiply(capacity.costPerWorkItemUsd()));
    }

    /** Empty if the scope fits. */
    public List<Excess> excess() {
        return excess(use(), iteration.capacity());
    }

    public static List<Excess> excess(Use use, Capacity capacity) {
        var excess = new ArrayList<Excess>();
        if (use.reviewHours().compareTo(capacity.reviewHours()) > 0) {
            excess.add(new Excess(Resource.REVIEW_TIME, use.reviewHours(), capacity.reviewHours()));
        }
        if (use.costUsd().compareTo(capacity.agentBudgetUsd()) > 0) {
            excess.add(new Excess(Resource.AGENT_BUDGET, use.costUsd(), capacity.agentBudgetUsd()));
        }
        return excess;
    }

    /** Whether it can be submitted: it commits something, and fits. */
    public void requireComplete() {
        if (entries.isEmpty()) {
            throw PlanningRefusedException.conflict("The iteration commits no requirement", null);
        }
        requireFits(excess());
    }

    static void requireFits(List<Excess> excess) {
        if (!excess.isEmpty()) {
            throw PlanningRefusedException.conflict(
                    "The scope exceeds the capacity: "
                            + String.join(" and ", excess.stream().map(Scope::inWords).toList()),
                    excess.getFirst().resource().name());
        }
    }

    private static String inWords(Excess excess) {
        return switch (excess.resource()) {
            case REVIEW_TIME -> "it needs %s hours of review and has %s"
                    .formatted(plain(excess.used()), plain(excess.available()));
            case AGENT_BUDGET -> "it needs $%s for agents and has $%s"
                    .formatted(plain(excess.used()), plain(excess.available()));
        };
    }

    private static String plain(BigDecimal amount) {
        return amount.stripTrailingZeros().toPlainString();
    }

    /**
     * Names everything that an approver agrees to: the goal, the length, the capacity, the workflow, and each version
     * with its work items. Any change gives another digest; work that goes on meanwhile does not.
     */
    public String digest(WorkflowRef workflow) {
        var text = new Digested()
                .add(iteration.project())
                .add(iteration.number())
                .add(iteration.goal())
                .add(iteration.weeks())
                .add(iteration.capacity().reviewHours().toPlainString())
                .add(iteration.capacity().agentBudgetUsd().toPlainString())
                .add(iteration.capacity().reviewMinutesPerWorkItem())
                .add(iteration.capacity().costPerWorkItemUsd().toPlainString())
                .add(workflow);
        for (var entry : entries) {
            text.add("requirement").add(entry.requirement().number()).add(entry.version().number());
            entry.slices().forEach(slice -> text.add(slice.id())
                    .add(slice.title())
                    .add(slice.text())
                    .add(slice.criteria())
                    .add(slice.dependsOn()));
        }
        return text.sha256();
    }

    /** Parts with their length, so that no two different contents give the same text. */
    static final class Digested {

        private final StringBuilder text = new StringBuilder();

        Digested add(Object part) {
            var value = String.valueOf(part);
            text.append(value.length()).append(':').append(value).append('\n');
            return this;
        }

        String sha256() {
            try {
                return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                        .digest(text.toString().getBytes(StandardCharsets.UTF_8)));
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
