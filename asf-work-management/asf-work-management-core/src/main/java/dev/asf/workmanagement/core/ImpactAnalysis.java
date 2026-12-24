package dev.asf.workmanagement.core;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.domain.model.AcceptanceCriterion;
import dev.asf.workmanagement.core.domain.model.Commitment;
import dev.asf.workmanagement.core.domain.model.Iteration;
import dev.asf.workmanagement.core.domain.model.RequirementVersion;
import dev.asf.workmanagement.core.domain.model.Slice;
import dev.asf.workmanagement.core.domain.model.WorkItemStatus;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * What a change of the scope of an active iteration does to its work. Pure, and computed again whenever somebody looks,
 * as work goes on meanwhile.
 */
public final class ImpactAnalysis {

    public enum Kind {
        NEW,
        CHANGED,
        REMOVED,
        UNCHANGED
    }

    /**
     * {@code before} and {@code now} are its texts, or null where the version does not have it. {@code tests} are those
     * that the Tester named for it so far.
     */
    public record Criterion(String id, Kind kind, String before, String now, List<String> tests) {}

    /**
     * A work item that serves a criterion which changes or goes. {@code criteria} are those. {@code cancel} says what
     * was decided about it; null if it is done, which nothing changes, or if nobody has decided.
     */
    public record AffectedWork(
            WorkItemId id, String title, WorkItemStatus status, boolean live, List<String> criteria, List<String> tests, Boolean cancel) {}

    /**
     * {@code undecided} are the affected work items that are not done and that nobody has decided about. {@code added}
     * are the work items that start, or wait, because of the change; {@code before} and {@code after} what the scope
     * uses, and {@code excess} what it takes too much of afterwards.
     */
    public record Impact(
            int requirement,
            Integer from,
            Integer to,
            List<Criterion> criteria,
            List<AffectedWork> work,
            List<WorkItemId> undecided,
            List<Slice> added,
            Scope.Use before,
            Scope.Use after,
            List<Scope.Excess> excess,
            String digest) {}

    private ImpactAnalysis() {}

    /**
     * @param to the version that the iteration is to commit, or null to take the requirement out
     * @param cancels what was decided about work items; without an entry they are taken to go on
     */
    public static Impact of(
            Iteration iteration, Backlog backlog, int number, Integer to, Map<WorkItemId, Boolean> cancels) {
        var requirement = RequirementRules.required(backlog, number);
        var from = iteration.commitment(number).map(Commitment::version).orElse(null);
        var old = from == null ? Optional.<RequirementVersion>empty() : requirement.version(from);
        var next = to == null ? Optional.<RequirementVersion>empty() : requirement.version(to);
        var works = Scope.work(iteration, backlog).stream()
                .filter(work -> work.link().requirement() == number && !work.cancelled())
                .toList();
        var criteria = criteria(old, next, works);
        var changing = criteria.stream()
                .filter(criterion -> criterion.kind() != Kind.UNCHANGED)
                .map(Criterion::id)
                .toList();
        var affected = works.stream()
                .filter(work -> to == null || work.link().criteria().stream().anyMatch(changing::contains))
                .map(work -> new AffectedWork(
                        work.id(),
                        work.title(),
                        work.status(),
                        work.live(),
                        work.link().criteria().stream()
                                .filter(id -> to == null || changing.contains(id))
                                .toList(),
                        tests(Stream.of(work), work.link().criteria()),
                        work.live() ? cancels.get(work.id()) : null))
                .toList();
        var cancelled = affected.stream()
                .filter(work -> Boolean.TRUE.equals(work.cancel()))
                .map(AffectedWork::id)
                .toList();

        var afterwards = backlog.without(cancelled);
        var changed = Iteration.createExisting(iteration.state());
        changed.changeScope(number, to, null);
        var before = Scope.of(iteration, backlog).use();
        var after = Scope.of(changed, afterwards);
        var added = next.map(version -> afterwards.works(number).left(version).stream()
                        .filter(slice -> afterwards.works(number).of(version.number(), slice).isEmpty())
                        .toList())
                .orElse(List.of());
        return new Impact(
                number,
                from,
                to,
                criteria,
                affected,
                affected.stream()
                        .filter(work -> work.live() && work.cancel() == null)
                        .map(AffectedWork::id)
                        .toList(),
                added,
                before,
                after.use(),
                after.excess(),
                digest(iteration, number, from, to, affected, added));
    }

    private static List<Criterion> criteria(
            Optional<RequirementVersion> old, Optional<RequirementVersion> next, List<RequirementWork> works) {
        var ids = new LinkedHashMap<String, String>();
        old.ifPresent(version -> version.content().criteria().forEach(one -> ids.put(one.id(), one.text())));
        var found = new ArrayList<Criterion>();
        next.ifPresent(version -> version.content().criteria().forEach(one -> {
            var before = ids.remove(one.id());
            found.add(new Criterion(
                    one.id(),
                    before == null ? Kind.NEW : before.equals(one.text()) ? Kind.UNCHANGED : Kind.CHANGED,
                    before,
                    one.text(),
                    tests(works.stream(), List.of(one.id()))));
        }));
        old.stream()
                .flatMap(version -> version.content().criteria().stream())
                .filter(one -> ids.containsKey(one.id()))
                .map(AcceptanceCriterion::id)
                .forEach(id -> found.add(new Criterion(
                        id, Kind.REMOVED, ids.get(id), null, tests(works.stream(), List.of(id)))));
        return found;
    }

    private static List<String> tests(Stream<RequirementWork> works, List<String> criteria) {
        return works.flatMap(work -> criteria.stream()
                        .filter(work.coverage()::containsKey)
                        .flatMap(id -> work.coverage().get(id).tests().stream()))
                .distinct()
                .toList();
    }

    /**
     * Covers what an approver agrees to: which work ends or goes on, and what is added. Work that only moves from stage
     * to stage changes nothing; work that ends does.
     */
    private static String digest(
            Iteration iteration, int number, Integer from, Integer to, List<AffectedWork> affected, List<Slice> added) {
        var text = new Scope.Digested()
                .add(iteration.project())
                .add(iteration.number())
                .add(number)
                .add(from)
                .add(to);
        affected.forEach(work -> text.add(work.id()).add(work.live()).add(work.cancel()));
        added.forEach(slice -> text.add(slice.id())
                .add(slice.title())
                .add(slice.text())
                .add(slice.criteria())
                .add(slice.dependsOn()));
        return text.sha256();
    }
}
