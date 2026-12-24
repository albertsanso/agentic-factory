package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** The iterations of projects, for other contexts. */
public interface IterationApi {

    /** The iteration of this project that is active or in review. */
    Optional<RunningIteration> running(String project);

    /** The requirements that the agent of the proposal {@code proposalId} was given; empty for any other ID. */
    default List<Candidate> candidates(WorkItemId proposalId) {
        return List.of();
    }

    /**
     * A requirement that an agent judges. {@code open} are those of its {@code criteria} that its work items must serve.
     * With {@code split}, its work items are known already.
     */
    record Candidate(int requirement, List<String> criteria, List<String> open, boolean split) {

        public Candidate {
            criteria = List.copyOf(criteria);
            open = List.copyOf(open);
        }
    }

    /** {@code endsAt} is when its time is over; {@code inReview} says that people decide about what is unfinished. */
    record RunningIteration(int number, Instant endsAt, boolean inReview) {}
}
