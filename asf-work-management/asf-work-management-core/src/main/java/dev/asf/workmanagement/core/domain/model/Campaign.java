package dev.asf.workmanagement.core.domain.model;

import dev.asf.workmanagement.core.CampaignRefusedException;
import dev.asf.workmanagement.core.domain.event.CampaignEndedEvent;
import dev.asf.workmanagement.core.domain.event.CampaignRepositoryLeftOutEvent;
import dev.asf.workmanagement.core.domain.event.CampaignResumedEvent;
import dev.asf.workmanagement.core.domain.event.CampaignStartedEvent;
import dev.asf.workmanagement.core.domain.event.CampaignStoppedEvent;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.albertsanso.commons.model.Entity;

/**
 * Aggregate root: one change across many repositories. A person changes it while it is {@code PREPARING}; its start
 * approves the brief, which then stays as it is. What a person does names the {@code revision} that they saw and is
 * refused for another one.
 */
public class Campaign extends Entity {

    private static final int MAX_TITLE = 200;
    private static final int MAX_TEXT = 20_000;
    private static final int MAX_CRITERIA = 30;

    private final UUID id;
    private Brief brief;
    private SearchCriterion criterion;
    /** Counts the changes of the criterion, so that an answer for an earlier one is not taken. */
    private int criterionRevision;
    private CampaignLimits limits;
    private BigDecimal budgetUsd;
    private String urgentReason;
    private CampaignStatus status;
    private long revision;
    private final String createdBy;
    private final Instant createdAt;
    private String startedBy;
    private Instant startedAt;
    private StopCause stopCause;
    private String stopReason;
    private final Map<String, CampaignMember> repositories = new LinkedHashMap<>();

    private Campaign(
            UUID id,
            Brief brief,
            SearchCriterion criterion,
            int criterionRevision,
            CampaignLimits limits,
            BigDecimal budgetUsd,
            String urgentReason,
            CampaignStatus status,
            long revision,
            String createdBy,
            Instant createdAt,
            String startedBy,
            Instant startedAt,
            StopCause stopCause,
            String stopReason,
            List<CampaignMember> repositories) {
        this.id = Objects.requireNonNull(id);
        this.brief = Objects.requireNonNull(brief);
        this.criterion = Objects.requireNonNull(criterion);
        this.criterionRevision = criterionRevision;
        this.limits = Objects.requireNonNull(limits);
        this.budgetUsd = budgetUsd;
        this.urgentReason = urgentReason;
        this.status = status;
        this.revision = revision;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
        this.startedBy = startedBy;
        this.startedAt = startedAt;
        this.stopCause = stopCause;
        this.stopReason = stopReason;
        repositories.forEach(repository -> this.repositories.put(repository.name(), repository));
    }

    /** What a person says about a campaign. {@code criteria} are the texts; the factory gives their IDs. */
    public record Description(
            String title,
            String instructions,
            List<String> criteria,
            SearchCriterion criterion,
            RequestedLimits limits,
            BigDecimal budgetUsd,
            String urgentReason) {

        public Description {
            criteria = criteria == null ? List.of() : List.copyOf(criteria);
            limits = limits == null ? RequestedLimits.NONE : limits;
        }
    }

    /** The limits that a person names; a part that is null keeps what there was. */
    public record RequestedLimits(Integer maxOpenPerProject, Integer maxOpen, Integer maxFailedPercent) {

        public static final RequestedLimits NONE = new RequestedLimits(null, null, null);

        CampaignLimits over(CampaignLimits base) {
            try {
                return new CampaignLimits(
                        maxOpenPerProject == null ? base.maxOpenPerProject() : maxOpenPerProject,
                        maxOpen == null ? base.maxOpen() : maxOpen,
                        maxFailedPercent == null ? base.maxFailedPercent() : maxFailedPercent);
            } catch (IllegalArgumentException e) {
                throw CampaignRefusedException.invalid(e.getMessage());
            }
        }
    }

    /** {@code defaults} are the limits of the factory, for those that the description leaves out. */
    public static Campaign create(
            UUID id,
            Description description,
            CampaignLimits defaults,
            List<CampaignMember> repositories,
            String actor,
            Instant now) {
        return new Campaign(
                id,
                brief(description),
                Objects.requireNonNull(description.criterion()),
                1,
                description.limits().over(defaults),
                budget(description.budgetUsd()),
                text(description.urgentReason()),
                CampaignStatus.PREPARING,
                1,
                actor,
                now,
                null,
                null,
                null,
                null,
                repositories);
    }

    /** A campaign loaded from storage: no events. */
    public static Campaign createExisting(
            UUID id,
            Brief brief,
            SearchCriterion criterion,
            int criterionRevision,
            CampaignLimits limits,
            BigDecimal budgetUsd,
            String urgentReason,
            CampaignStatus status,
            long revision,
            String createdBy,
            Instant createdAt,
            String startedBy,
            Instant startedAt,
            StopCause stopCause,
            String stopReason,
            List<CampaignMember> repositories) {
        return new Campaign(
                id, brief, criterion, criterionRevision, limits, budgetUsd, urgentReason, status, revision, createdBy,
                createdAt, startedBy, startedAt, stopCause, stopReason, repositories);
    }

    private static Brief brief(Description description) {
        var title = text(description.title());
        if (title == null || title.length() > MAX_TITLE || title.contains("\n")) {
            throw CampaignRefusedException.invalid("A campaign has a title of one line with at most 200 characters");
        }
        var instructions = text(description.instructions());
        if (instructions == null || instructions.length() > MAX_TEXT) {
            throw CampaignRefusedException.invalid("A campaign has instructions of at most 20000 characters");
        }
        if (description.criteria().size() > MAX_CRITERIA) {
            throw CampaignRefusedException.invalid("A campaign has at most 30 acceptance criteria");
        }
        var criteria = new ArrayList<Brief.Criterion>();
        for (var one : description.criteria()) {
            var criterion = text(one);
            if (criterion == null || criterion.length() > 2000) {
                throw CampaignRefusedException.invalid("An acceptance criterion has at most 2000 characters and a text");
            }
            criteria.add(new Brief.Criterion("C" + (criteria.size() + 1), criterion));
        }
        return new Brief(title, instructions, criteria);
    }

    private static String text(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }

    private static BigDecimal budget(BigDecimal budget) {
        if (budget != null && budget.signum() <= 0) {
            throw CampaignRefusedException.invalid("A budget is more than nothing");
        }
        return budget == null ? null : budget.stripTrailingZeros();
    }

    public void requireRevision(long seen) {
        if (seen != revision) {
            throw CampaignRefusedException.conflict("The campaign changed meanwhile: look at it again");
        }
    }

    private void requireOpen() {
        if (status == CampaignStatus.DONE || status == CampaignStatus.ENDED) {
            throw CampaignRefusedException.conflict("The campaign has ended");
        }
    }

    /**
     * Changes the description. After the start only the budget can change; a changed criterion of the search starts
     * all searches again, and keeps what was chosen.
     */
    public void change(Description description) {
        requireOpen();
        var changedBrief = brief(description);
        var changedBudget = budget(description.budgetUsd());
        var changedLimits = description.limits().over(limits);
        if (status != CampaignStatus.PREPARING) {
            if (!changedBrief.equals(brief)
                    || !description.criterion().equals(criterion)
                    || !changedLimits.equals(limits)
                    || !Objects.equals(text(description.urgentReason()), urgentReason)) {
                throw CampaignRefusedException.conflict(
                        "The campaign has started, and work already follows it: only its budget can change");
            }
            budgetUsd = changedBudget;
            revision++;
            return;
        }
        brief = changedBrief;
        limits = changedLimits;
        budgetUsd = changedBudget;
        urgentReason = text(description.urgentReason());
        if (!description.criterion().equals(criterion)) {
            criterion = description.criterion();
            searchAllAgain();
        }
        revision++;
    }

    private void searchAllAgain() {
        criterionRevision++;
        repositories.replaceAll((_, repository) -> repository.delivers()
                ? repository.searched(RepositorySearchState.waiting())
                : repository);
    }

    /** Searches again, in the repositories that are configured now. */
    public void searchAgain(List<CampaignMember> configured) {
        requirePreparing("The campaign has started: end it and start another to search again");
        var now = new LinkedHashMap<String, CampaignMember>();
        for (var repository : configured) {
            var before = repositories.get(repository.name());
            now.put(
                    repository.name(),
                    before == null
                            ? repository
                            : new CampaignMember(
                                    before.name(), repository.delivers(), repository.search(),
                                    before.chosen() && repository.delivers(), before.pilot() && repository.delivers(),
                                    before.byHand(), false, false, null, null));
        }
        repositories.clear();
        repositories.putAll(now);
        criterionRevision++;
        revision++;
    }

    private void requirePreparing(String reason) {
        requireOpen();
        if (status != CampaignStatus.PREPARING) {
            throw CampaignRefusedException.conflict(reason);
        }
    }

    /** The targets, and among them the pilot, in place of what was chosen before. */
    public void choose(Set<String> targets, Set<String> pilot) {
        requirePreparing("The repositories of a started campaign cannot be chosen again: leave one out instead");
        if (!targets.containsAll(pilot)) {
            throw CampaignRefusedException.invalid("A repository of the pilot must be among the chosen ones");
        }
        for (var name : targets) {
            var repository = repositories.get(name);
            if (repository == null) {
                throw CampaignRefusedException.invalid("'%s' is not a configured repository".formatted(name));
            }
            if (!repository.delivers()) {
                throw CampaignRefusedException.invalid(
                        "'%s' cannot be chosen, as it does not deliver pull requests".formatted(name));
            }
        }
        repositories.replaceAll((name, repository) ->
                repository.choose(targets.contains(name), pilot.contains(name)));
        revision++;
    }

    /** Checks what the start needs, apart from what only other contexts know. */
    public void start(String actor, Instant now) {
        requirePreparing("The campaign has started already");
        if (brief.criteria().isEmpty()) {
            throw CampaignRefusedException.invalid("A campaign needs at least one acceptance criterion");
        }
        if (repositories.values().stream().noneMatch(CampaignMember::target)) {
            throw CampaignRefusedException.invalid("Choose at least one repository");
        }
        if (repositories.values().stream().noneMatch(one -> one.target() && one.pilot())) {
            throw CampaignRefusedException.invalid(
                    "Choose at least one repository of the pilot, which is tried first");
        }
        status = CampaignStatus.RUNNING;
        startedBy = actor;
        startedAt = now;
        revision++;
        publishEvent(CampaignStartedEvent.of(
                id,
                actor,
                (int) repositories.values().stream().filter(CampaignMember::target).count(),
                brief.sha256()));
    }

    /** Figures of a stop, for the journal. */
    public record Figures(int failed, int ended, BigDecimal costUsd) {}

    public void stop(StopCause cause, String actor, String reason, Figures figures) {
        requireOpen();
        if (status != CampaignStatus.RUNNING) {
            throw CampaignRefusedException.conflict("Only a running campaign can be stopped");
        }
        status = CampaignStatus.STOPPED;
        stopCause = cause;
        stopReason = text(reason);
        revision++;
        publishEvent(CampaignStoppedEvent.of(
                id,
                cause.name(),
                figures.failed(),
                figures.ended(),
                figures.costUsd() == null ? null : figures.costUsd().toPlainString(),
                budgetUsd == null ? null : budgetUsd.toPlainString(),
                actor));
    }

    /**
     * Lets a stopped campaign start again. The failures of the {@code failed} repositories no longer count; their
     * names are those that have failed now.
     */
    public void resume(String actor, String reason, BigDecimal costUsd, Set<String> failed) {
        requireOpen();
        if (status != CampaignStatus.STOPPED) {
            throw CampaignRefusedException.conflict("Only a stopped campaign can be resumed");
        }
        if (text(reason) == null) {
            throw CampaignRefusedException.invalid("Say why the campaign goes on");
        }
        if (budgetUsd != null && costUsd.compareTo(budgetUsd) >= 0) {
            throw CampaignRefusedException.conflict(
                    "The budget of %s USD is used up with %s USD: raise it first"
                            .formatted(budgetUsd.toPlainString(), costUsd.toPlainString()));
        }
        status = CampaignStatus.RUNNING;
        stopCause = null;
        stopReason = null;
        repositories.replaceAll((name, repository) -> failed.contains(name) ? repository.excuse(true) : repository);
        revision++;
        publishEvent(CampaignResumedEvent.of(id, actor, failed.size()));
    }

    /** A person ends it earlier; the caller cancels its open work if they ask for that. */
    public void end(String actor, boolean cancelledWork) {
        requireOpen();
        status = CampaignStatus.ENDED;
        stopCause = null;
        revision++;
        publishEvent(CampaignEndedEvent.of(id, actor, cancelledWork));
    }

    /** Every target has ended. */
    public void done() {
        requireOpen();
        status = CampaignStatus.DONE;
        stopCause = null;
        stopReason = null;
        revision++;
        publishEvent(CampaignEndedEvent.of(id, null, false));
    }

    /**
     * Leaves out a target whose work has not started. The last of a pilot of which none has started stays, as nothing
     * would be tried first.
     */
    public void leaveOut(String name, String actor) {
        requireOpen();
        if (status == CampaignStatus.PREPARING) {
            throw CampaignRefusedException.conflict("Before the start, just do not choose it");
        }
        var repository = repositories.get(name);
        if (repository == null || !repository.target()) {
            throw CampaignRefusedException.invalid("'%s' is no repository of this campaign".formatted(name));
        }
        if (repository.workItem() != null) {
            throw CampaignRefusedException.conflict(
                    "The work in '%s' has started: cancel its work item instead".formatted(name));
        }
        if (repository.pilot()
                && repositories.values().stream()
                        .noneMatch(other -> other.target() && other.pilot() && !other.name().equals(name))
                && repositories.values().stream().noneMatch(other -> other.pilot() && other.workItem() != null)) {
            throw CampaignRefusedException.conflict(
                    "'%s' is all of the pilot, and nothing would be tried first".formatted(name));
        }
        repositories.put(name, repository.leave());
        revision++;
        publishEvent(CampaignRepositoryLeftOutEvent.of(id, name, actor));
    }

    /** Replaces what the factory records about a repository: a search, a start, a reason to wait, an excuse. */
    public void record(CampaignMember repository) {
        repositories.put(repository.name(), repository);
    }

    public UUID id() {
        return id;
    }

    public Brief brief() {
        return brief;
    }

    public SearchCriterion criterion() {
        return criterion;
    }

    public int criterionRevision() {
        return criterionRevision;
    }

    public CampaignLimits limits() {
        return limits;
    }

    public BigDecimal budgetUsd() {
        return budgetUsd;
    }

    public String urgentReason() {
        return urgentReason;
    }

    public CampaignStatus status() {
        return status;
    }

    public long revision() {
        return revision;
    }

    public String createdBy() {
        return createdBy;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public String startedBy() {
        return startedBy;
    }

    public Instant startedAt() {
        return startedAt;
    }

    public StopCause stopCause() {
        return stopCause;
    }

    public String stopReason() {
        return stopReason;
    }

    /** By name, in the order of their first appearance. */
    public List<CampaignMember> repositories() {
        return List.copyOf(repositories.values());
    }

    public CampaignMember repository(String name) {
        return repositories.get(name);
    }
}
