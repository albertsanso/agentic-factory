package dev.asf.governance.core.domain.model;

import dev.asf.governance.core.MergeRefusedException;
import dev.asf.governance.core.MergeRejection;
import dev.asf.governance.core.domain.event.MergeDrawnEvent;
import dev.asf.governance.core.domain.event.MergeReviewedEvent;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.albertsanso.commons.model.Entity;

/**
 * Aggregate root: one merge without a person, drawn for review or not, one for each work item. A drawn one is decided
 * once, by a code owner of the project who did not request the work. The decision changes nothing in the repository.
 */
public class MergeSample extends Entity {

    /** Its members decide about tier 2 too. */
    public static final String REVIEWER = "code-owner";

    public static final int MAX_DESCRIPTION = 4000;

    private final WorkItemId workItemId;
    private final String project;
    private final String requester;
    private final String mergeCommit;
    private final Instant mergedAt;
    private MergeSampleState state;
    private String decidedBy;
    private Instant decidedAt;
    private String description;

    private MergeSample(
            WorkItemId workItemId,
            String project,
            String requester,
            String mergeCommit,
            Instant mergedAt,
            MergeSampleState state,
            String decidedBy,
            Instant decidedAt,
            String description) {
        this.workItemId = Objects.requireNonNull(workItemId, "workItemId must not be null");
        this.project = Objects.requireNonNull(project, "project must not be null");
        this.requester = Objects.requireNonNull(requester, "requester must not be null");
        this.mergeCommit = Objects.requireNonNull(mergeCommit, "mergeCommit must not be null");
        this.mergedAt = Objects.requireNonNull(mergedAt, "mergedAt must not be null");
        this.state = Objects.requireNonNull(state, "state must not be null");
        this.decidedBy = decidedBy;
        this.decidedAt = decidedAt;
        this.description = description;
    }

    /** A merge that was just recorded; {@code drawn} says whether people are to review it. */
    public static MergeSample draw(
            WorkItemId workItemId,
            String project,
            String requester,
            String mergeCommit,
            Instant mergedAt,
            boolean drawn) {
        var sample = new MergeSample(
                workItemId, project, requester, mergeCommit, mergedAt,
                drawn ? MergeSampleState.WAITING : MergeSampleState.NOT_DRAWN, null, null, null);
        sample.publishEvent(MergeDrawnEvent.of(workItemId, drawn));
        return sample;
    }

    public static MergeSample createExisting(
            WorkItemId workItemId,
            String project,
            String requester,
            String mergeCommit,
            Instant mergedAt,
            MergeSampleState state,
            String decidedBy,
            Instant decidedAt,
            String description) {
        return new MergeSample(
                workItemId, project, requester, mergeCommit, mergedAt, state, decidedBy, decidedAt, description);
    }

    /** Why this person cannot decide now; empty if they can. {@code roles} are theirs in the project of the work. */
    public Optional<MergeRejection> refusal(String user, Set<String> roles) {
        if (state == MergeSampleState.NOT_DRAWN) {
            return Optional.of(MergeRejection.NOT_DRAWN);
        }
        if (state != MergeSampleState.WAITING) {
            return Optional.of(MergeRejection.ALREADY_DECIDED);
        }
        if (requester.equals(user)) {
            return Optional.of(MergeRejection.REQUESTER);
        }
        return roles.contains(REVIEWER) ? Optional.empty() : Optional.of(MergeRejection.NOT_A_REVIEWER);
    }

    /** {@code commit} is the merge that the person looked at. */
    public void review(
            String user, Set<String> roles, String commit, boolean defect, String why, Instant now) {
        refusal(user, roles).ifPresent(rejection -> {
            throw new MergeRefusedException(rejection);
        });
        if (!mergeCommit.equals(commit)) {
            throw new MergeRefusedException(MergeRejection.ANOTHER_COMMIT);
        }
        if (defect && (why == null || why.isBlank())) {
            throw new MergeRefusedException(MergeRejection.NO_DESCRIPTION);
        }
        if (defect && why.length() > MAX_DESCRIPTION) {
            throw new MergeRefusedException(MergeRejection.DESCRIPTION_TOO_LONG);
        }
        state = defect ? MergeSampleState.DEFECT : MergeSampleState.PASSED;
        decidedBy = user;
        decidedAt = now;
        description = defect ? why.strip() : null;
        publishEvent(MergeReviewedEvent.of(workItemId, defect, user));
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String project() {
        return project;
    }

    public String requester() {
        return requester;
    }

    public String mergeCommit() {
        return mergeCommit;
    }

    public Instant mergedAt() {
        return mergedAt;
    }

    public MergeSampleState state() {
        return state;
    }

    /** Null until decided. */
    public String decidedBy() {
        return decidedBy;
    }

    public Instant decidedAt() {
        return decidedAt;
    }

    /** Null unless a defect was found. */
    public String description() {
        return description;
    }
}
