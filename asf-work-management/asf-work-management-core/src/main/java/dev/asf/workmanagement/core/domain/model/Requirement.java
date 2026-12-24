package dev.asf.workmanagement.core.domain.model;

import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.core.PlanningRefusedException;
import dev.asf.workmanagement.core.domain.event.RequirementArrangedEvent;
import dev.asf.workmanagement.core.domain.event.RequirementSplitEvent;
import dev.asf.workmanagement.core.domain.event.RequirementStartedEvent;
import dev.asf.workmanagement.core.domain.event.RequirementWrittenEvent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.albertsanso.commons.model.Entity;

/**
 * Aggregate root: something that the product of a project must do, in all its versions. What concerns other
 * requirements, such as a circle of dependencies, is checked by {@code RequirementRules}.
 *
 * <p>{@code revision} counts the changes, so that nobody overwrites what they have not seen.
 */
public class Requirement extends Entity {

    private static final int MAX_PRIORITY = 1_000_000;

    private final String project;
    private final int number;
    private final RequirementLevel level;
    private Integer parent;
    private Integer priority;
    private String owner;
    private final List<RequirementVersion> versions;
    private WorkInForce inForce;
    private int revision;

    private Requirement(
            String project,
            int number,
            RequirementLevel level,
            Integer parent,
            Integer priority,
            String owner,
            List<RequirementVersion> versions,
            WorkInForce inForce,
            int revision) {
        this.project = Objects.requireNonNull(project, "project must not be null");
        this.number = number;
        this.level = level;
        this.parent = parent;
        this.priority = priority;
        this.owner = owner;
        this.versions = new ArrayList<>(versions);
        this.inForce = inForce;
        this.revision = revision;
    }

    public static Requirement createNew(
            String project,
            int number,
            RequirementLevel level,
            Integer parent,
            Integer priority,
            String owner,
            RequirementContent content,
            String actor,
            Instant now) {
        if (level == null) {
            throw PlanningRefusedException.invalid("The level is epic, feature or story", "level");
        }
        var requirement = new Requirement(
                project, number, level, null, null, null, List.of(), null, 1);
        requirement.arranged(priority, owner, parent);
        requirement.append(content, actor, now);
        return requirement;
    }

    /** A requirement loaded from storage: no events. {@code versions} are oldest first. */
    public static Requirement createExisting(
            String project,
            int number,
            RequirementLevel level,
            Integer parent,
            Integer priority,
            String owner,
            List<RequirementVersion> versions,
            WorkInForce inForce,
            int revision) {
        return new Requirement(project, number, level, parent, priority, owner, versions, inForce, revision);
    }

    /** Appends a version to {@code basedOn}, which must be the latest. The same content is no new version. */
    public void write(int basedOn, RequirementContent content, String actor, Instant now) {
        requireLatest(basedOn);
        if (latest().content().equals(content)) {
            return;
        }
        append(content, actor, now);
        revision++;
    }

    private void append(RequirementContent content, String actor, Instant now) {
        if (level == RequirementLevel.EPIC && content.repository() != null) {
            throw PlanningRefusedException.invalid(
                    "An epic has no repository: write a feature or story for each repository", "repository");
        }
        if (level == RequirementLevel.EPIC && !content.dependsOn().isEmpty()) {
            throw PlanningRefusedException.invalid("An epic depends on nothing: its features and stories do", "dependsOn");
        }
        if (content.dependsOn().contains(number)) {
            throw PlanningRefusedException.invalid("A requirement cannot depend on itself", "dependsOn");
        }
        var version = new RequirementVersion(versions.size() + 1, content, null, actor, now);
        versions.add(version);
        publishEvent(RequirementWrittenEvent.of(project, number, version.number(), actor));
    }

    /** Changes what belongs to no version. The same values change nothing. */
    public void arrange(int read, Integer priority, String owner, Integer parent, String actor) {
        requireRevision(read);
        var priorityBefore = this.priority;
        var ownerBefore = this.owner;
        var parentBefore = this.parent;
        arranged(priority, owner, parent);
        if (Objects.equals(priorityBefore, this.priority)
                && Objects.equals(ownerBefore, this.owner)
                && Objects.equals(parentBefore, this.parent)) {
            return;
        }
        revision++;
        publishEvent(RequirementArrangedEvent.of(
                project, number, priorityBefore, this.priority, ownerBefore, this.owner, parentBefore, this.parent,
                actor));
    }

    private void arranged(Integer priority, String owner, Integer parent) {
        if (priority != null && (priority < 1 || priority > MAX_PRIORITY)) {
            throw PlanningRefusedException.invalid(
                    "A priority is a number from 1, which comes first, to " + MAX_PRIORITY, "priority");
        }
        if (owner == null || owner.isBlank()) {
            throw PlanningRefusedException.invalid("A requirement needs an owner", "owner");
        }
        if (parent != null && level == RequirementLevel.EPIC) {
            throw PlanningRefusedException.invalid("An epic belongs to no other epic", "parent");
        }
        this.priority = priority;
        this.owner = owner;
        this.parent = parent;
    }

    /**
     * Splits the version {@code version}, which must be the latest and have no work yet, into work items.
     *
     * @param open the criteria that nothing covers yet
     * @param hasWork whether a work item of this version exists
     * @param author who does it, or null for an agent
     */
    public void split(int version, int read, List<Slice> slices, Collection<String> open, boolean hasWork, String author) {
        requireLatest(version);
        requireRevision(read);
        split(slices, open, hasWork, author);
    }

    /** Splits the latest version as an agent proposed it. */
    public void splitByAgent(List<Slice> slices, Collection<String> open) {
        split(slices, open, false, null);
    }

    private void split(List<Slice> slices, Collection<String> open, boolean hasWork, String author) {
        if (level == RequirementLevel.EPIC) {
            throw PlanningRefusedException.invalid("An epic gets no work of its own: split it into features or stories", null);
        }
        if (hasWork || (inForce != null && inForce.version() == latest().number())) {
            throw PlanningRefusedException.conflict(
                    "Work on version %d has started. Write a new version to split it otherwise"
                            .formatted(latest().number()),
                    null);
        }
        Split.check(slices, latest().criterionIds(), open);
        var split = new Split(author, slices);
        if (split.equals(latest().split())) {
            return;
        }
        versions.set(versions.size() - 1, latest().with(split));
        revision++;
        publishEvent(RequirementSplitEvent.of(project, number, latest().number(), slices.size(), author));
    }

    /**
     * Puts the latest version in force in continuous flow: its slices start once nothing holds them back. Repeating it
     * changes nothing.
     */
    public void start(int version, String actor) {
        requireLatest(version);
        var started = WorkInForce.continuous(version);
        if (started.equals(inForce)) {
            return;
        }
        inForce = started;
        revision++;
        publishEvent(RequirementStartedEvent.of(project, number, version, actor));
    }

    /** What an iteration starts instead of a person: a version that need not be the latest. */
    public void commit(int version, int iteration, WorkflowRef workflow) {
        version(version).orElseThrow();
        inForce = new WorkInForce(version, iteration, workflow);
    }

    /** Slices that wait no longer start. Work that exists goes on. */
    public void release() {
        inForce = null;
    }

    private void requireLatest(int version) {
        if (version != latest().number()) {
            throw PlanningRefusedException.conflict(
                    "Version %d is the latest one by now. Read it before you change anything".formatted(latest().number()),
                    null);
        }
    }

    private void requireRevision(int read) {
        if (read != revision) {
            throw PlanningRefusedException.conflict(
                    "Somebody else changed the requirement in the meantime. Read it again", null);
        }
    }

    public RequirementVersion latest() {
        return versions.getLast();
    }

    public Optional<RequirementVersion> version(int number) {
        return number < 1 || number > versions.size() ? Optional.empty() : Optional.of(versions.get(number - 1));
    }

    public String project() {
        return project;
    }

    public int number() {
        return number;
    }

    public RequirementLevel level() {
        return level;
    }

    /** The number of its epic, or null. */
    public Integer parent() {
        return parent;
    }

    /** From 1, which comes first; null if nobody has set it. */
    public Integer priority() {
        return priority;
    }

    public String owner() {
        return owner;
    }

    /** Oldest first. */
    public List<RequirementVersion> versions() {
        return List.copyOf(versions);
    }

    /** Null while no slice may start. */
    public WorkInForce inForce() {
        return inForce;
    }

    public int revision() {
        return revision;
    }
}
