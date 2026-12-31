package dev.asf.workmanagement.core;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.domain.model.Requirement;
import dev.asf.workmanagement.core.domain.model.RequirementLevel;
import dev.asf.workmanagement.core.domain.model.RequirementStatus;
import dev.asf.workmanagement.core.domain.model.RequirementVersion;
import dev.asf.workmanagement.core.domain.model.Slice;
import dev.asf.workmanagement.core.domain.model.WorkItemStatus;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** All requirements of a project with their work: their order, their status, and which work may start now. Pure. */
public class Backlog {

    /** By priority, those without one last, and then by number. */
    private static final Comparator<Requirement> ORDER = Comparator.comparing(
                    Requirement::priority, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(Requirement::number);

    private final Map<Integer, Requirement> requirements;
    private final Map<Integer, RequirementWorks> works = new TreeMap<>();
    private final Set<Integer> planned;

    /** {@code planned} are the numbers in the scope of an iteration that has not started. */
    public Backlog(Collection<Requirement> requirements, Collection<RequirementWork> works, Set<Integer> planned) {
        this.requirements = requirements.stream()
                .collect(Collectors.toMap(Requirement::number, r -> r, (first, _) -> first, TreeMap::new));
        var byRequirement = works.stream().collect(Collectors.groupingBy(work -> work.link().requirement()));
        this.requirements.forEach((number, requirement) -> this.works.put(
                number, new RequirementWorks(requirement, byRequirement.getOrDefault(number, List.of()))));
        this.planned = Set.copyOf(planned);
    }

    /** The same one as if these work items had been cancelled. */
    Backlog without(Collection<WorkItemId> cancelled) {
        return new Backlog(
                requirements.values(),
                works.values().stream()
                        .flatMap(own -> own.all().stream())
                        .map(work -> cancelled.contains(work.id())
                                ? new RequirementWork(
                                        work.id(), work.link(), work.title(), WorkItemStatus.CANCELLED, Map.of())
                                : work)
                        .toList(),
                planned);
    }

    public List<Requirement> ordered() {
        return requirements.values().stream().sorted(ORDER).toList();
    }

    public List<RequirementSummary> summaries() {
        return ordered().stream()
                .map(requirement -> RequirementSummary.of(this, requirement.number()))
                .toList();
    }

    public Optional<Requirement> find(int number) {
        return Optional.ofNullable(requirements.get(number));
    }

    public RequirementWorks works(int number) {
        return works.get(number);
    }

    public List<Requirement> children(int epic) {
        return ordered().stream()
                .filter(requirement -> requirement.parent() != null && requirement.parent() == epic)
                .toList();
    }

    public RequirementStatus status(int number) {
        var requirement = requirements.get(number);
        if (requirement.level() != RequirementLevel.EPIC) {
            return works.get(number).status(planned.contains(number));
        }
        var children = children(number).stream().map(child -> status(child.number())).toList();
        if (!children.isEmpty() && children.stream().allMatch(RequirementStatus.DEPLOYED::equals)) {
            return RequirementStatus.DEPLOYED;
        }
        if (!children.isEmpty() && children.stream().allMatch(RequirementStatus::delivered)) {
            return RequirementStatus.DELIVERED;
        }
        if (children.contains(RequirementStatus.IN_PROGRESS)) {
            return RequirementStatus.IN_PROGRESS;
        }
        if (children.stream().anyMatch(RequirementStatus::delivered)
                || children.contains(RequirementStatus.PARTIALLY_DELIVERED)) {
            return RequirementStatus.PARTIALLY_DELIVERED;
        }
        return children.contains(RequirementStatus.PLANNED) ? RequirementStatus.PLANNED : RequirementStatus.OPEN;
    }

    /** The requirements that {@code version} depends on and whose work is not finished, by number. */
    public List<Integer> unfinishedDependencies(RequirementVersion version) {
        return version.content().dependsOn().stream()
                .filter(number -> !works.containsKey(number) || !works.get(number).finished())
                .toList();
    }

    /** A slice that nothing holds back any more. */
    public record Due(Requirement requirement, RequirementVersion version, Slice slice) {}

    /** What may start now: of the requirements in force, the slices for which everything that they wait for is done. */
    public List<Due> due() {
        var due = new ArrayList<Due>();
        for (var requirement : ordered()) {
            if (requirement.inForce() == null) {
                continue;
            }
            var version = requirement.version(requirement.inForce().version()).orElseThrow();
            if (!unfinishedDependencies(version).isEmpty()) {
                continue;
            }
            var own = works.get(requirement.number());
            for (var slice : own.waiting()) {
                if (waitsFor(own, version, slice).isEmpty()) {
                    due.add(new Due(requirement, version, slice));
                }
            }
        }
        return due;
    }

    /** The slices of the same requirement that this one still waits for. */
    public List<String> waitsFor(RequirementWorks own, RequirementVersion version, Slice slice) {
        return slice.dependsOn().stream()
                .filter(id -> own.slices(version).stream()
                        .filter(other -> other.id().equals(id))
                        .flatMap(other -> own.of(version.number(), other).stream())
                        .noneMatch(RequirementWork::done))
                .toList();
    }
}
