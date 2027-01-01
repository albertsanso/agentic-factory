package dev.asf.changedelivery.core.domain.model;

import java.time.Instant;
import java.util.List;

/**
 * What the factory knows about merging a pull request without a person. {@code outlook} is what the last look found,
 * null where the project does not let the factory merge; {@code grounds} what the last request rested on, null before
 * the first; and {@code automatic} whether the factory merged it, null before a merge and for one from before.
 */
public record MergeState(Outlook outlook, Grounds grounds, Boolean automatic) {

    public static final MergeState NONE = new MergeState(null, null, null);

    public enum Standing {
        /** Nothing is against it but what may pass by itself. */
        WAITING,
        /** A person has to merge, or something has to change. */
        HELD,
        MERGED
    }

    /** {@code refusal} is the last time that the platform did not merge, or null. */
    public record Outlook(Standing standing, List<MergeHold> holds, Refusal refusal) {

        public Outlook {
            holds = List.copyOf(holds);
        }
    }

    /** The platform refused {@code head} in the state {@code state} at {@code at}, for {@code reason}. */
    public record Refusal(String head, String state, Instant at, String reason) {}

    /** What a request to merge rested on. */
    public record Grounds(String head, int tier, String policyVersion, List<String> checks, Instant at) {

        public Grounds {
            checks = List.copyOf(checks);
        }
    }
}
