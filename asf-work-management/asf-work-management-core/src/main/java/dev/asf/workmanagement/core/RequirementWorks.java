package dev.asf.workmanagement.core;

import dev.asf.workmanagement.core.domain.model.Requirement;
import dev.asf.workmanagement.core.domain.model.RequirementStatus;
import dev.asf.workmanagement.core.domain.model.RequirementVersion;
import dev.asf.workmanagement.core.domain.model.Slice;
import dev.asf.workmanagement.core.domain.model.WorkInForce;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A feature or story with its work items: what they cover, what is still to do, and the status that follows. Pure:
 * the same input gives the same answer.
 */
public class RequirementWorks {

    private final Requirement requirement;
    private final List<RequirementWork> works;

    /** {@code works} are those of this requirement. */
    public RequirementWorks(Requirement requirement, List<RequirementWork> works) {
        this.requirement = requirement;
        this.works = List.copyOf(works);
    }

    public List<RequirementWork> all() {
        return works;
    }

    /** Whether a work item of this version exists that was not cancelled. */
    public boolean hasWork(int version) {
        return works.stream().anyMatch(work -> work.link().version() == version && !work.cancelled());
    }

    /**
     * The work items that serve the criterion {@code id} of the latest version. Those of an earlier version count
     * where the criterion is the same in both; cancelled ones never do.
     */
    public List<RequirementWork> serving(String id) {
        return serving(requirement.latest(), id);
    }

    List<RequirementWork> serving(RequirementVersion version, String id) {
        return works.stream()
                .filter(work -> !work.cancelled() && work.link().criteria().contains(id))
                .filter(work -> requirement.version(work.link().version())
                        .filter(theirs -> version.sharesCriterion(id, theirs))
                        .isPresent())
                .toList();
    }

    /**
     * Whether every work item that serves the criterion of the latest version is done, with a test for it in each, and
     * none is still to start.
     */
    public boolean covers(String id) {
        return covers(requirement.latest(), id);
    }

    boolean covers(RequirementVersion version, String id) {
        var serving = serving(version, id);
        return !serving.isEmpty()
                && serving.stream().allMatch(work -> work.covers(id))
                && waiting().stream().noneMatch(slice -> slice.criteria().contains(id)
                        && version.sharesCriterion(id, requirement.version(inForce().version()).orElseThrow()));
    }

    /** The criteria of the latest version that nothing covers yet. */
    public List<String> open() {
        return open(requirement.latest());
    }

    public List<String> open(RequirementVersion version) {
        return version.criterionIds().stream().filter(id -> !covers(version, id)).toList();
    }

    /**
     * The work items that a version becomes. One that nobody has split becomes one, which serves what is neither
     * covered nor being worked on; if there is nothing of that kind, it becomes none.
     */
    public List<Slice> slices(RequirementVersion version) {
        if (version.split() != null) {
            return version.split().slices();
        }
        var existing = works.stream()
                .filter(work -> work.link().version() == version.number() && counts(work))
                .findFirst();
        var criteria = existing.map(work -> work.link().criteria()).orElseGet(() -> unserved(version));
        return criteria.isEmpty()
                ? List.of()
                : List.of(new Slice(Slice.WHOLE, version.content().title(), "", criteria, List.of()));
    }

    /** Without {@link #covers}, which asks for the slices itself. */
    private List<String> unserved(RequirementVersion version) {
        return version.criterionIds().stream()
                .filter(id -> {
                    var serving = serving(version, id);
                    return serving.isEmpty()
                            || (serving.stream().noneMatch(RequirementWork::live)
                                    && !serving.stream().allMatch(work -> work.covers(id)));
                })
                .toList();
    }

    /**
     * The work item that this slice became. A cancelled one counts only while what started it is in force, so that a
     * slice whose work was given up can start again with another iteration.
     */
    public Optional<RequirementWork> of(int version, Slice slice) {
        return works.stream()
                .filter(work -> work.link().version() == version && work.link().slice().equals(slice.id()))
                .filter(this::counts)
                .max(Comparator.comparing((RequirementWork work) -> !work.cancelled()));
    }

    private boolean counts(RequirementWork work) {
        return !work.cancelled()
                || (inForce() != null
                        && Objects.equals(work.link().iteration(), inForce().iteration())
                        && work.link().version() == inForce().version());
    }

    /** The slices of a version whose work is not done, whether it runs or not. */
    public List<Slice> left(RequirementVersion version) {
        return slices(version).stream()
                .filter(slice -> of(version.number(), slice).filter(RequirementWork::done).isEmpty())
                .toList();
    }

    /** The slices in force that have no work item yet. */
    public List<Slice> waiting() {
        if (inForce() == null) {
            return List.of();
        }
        var version = requirement.version(inForce().version()).orElseThrow();
        return slices(version).stream()
                .filter(slice -> of(version.number(), slice).isEmpty())
                .toList();
    }

    /**
     * Whether nothing of its work is left, so that what depends on it may start: of the version in force, or else of
     * the last one that got work. What the tests cover is another question.
     */
    public boolean finished() {
        var last = works.stream().filter(work -> !work.cancelled()).mapToInt(work -> work.link().version()).max();
        if (inForce() == null && last.isEmpty()) {
            return false;
        }
        var version = requirement
                .version(inForce() != null ? inForce().version() : last.getAsInt())
                .orElseThrow();
        return works.stream().noneMatch(RequirementWork::live)
                && works.stream().anyMatch(RequirementWork::done)
                && slices(version).stream()
                        .allMatch(slice -> of(version.number(), slice).filter(RequirementWork::done).isPresent());
    }

    /** {@code planned} says whether it is in the scope of an iteration that has not started. */
    public RequirementStatus status(boolean planned) {
        var ids = requirement.latest().criterionIds();
        if (works.stream().anyMatch(RequirementWork::live) || !waiting().isEmpty()) {
            return RequirementStatus.IN_PROGRESS;
        }
        if (works.stream().anyMatch(RequirementWork::done)) {
            if (ids.isEmpty() || !open().isEmpty()) {
                return RequirementStatus.PARTIALLY_DELIVERED;
            }
            return works.stream().filter(work -> !work.cancelled()).allMatch(RequirementWork::inProduction)
                    ? RequirementStatus.DEPLOYED
                    : RequirementStatus.DELIVERED;
        }
        return planned ? RequirementStatus.PLANNED : RequirementStatus.OPEN;
    }

    private WorkInForce inForce() {
        return requirement.inForce();
    }
}
