package dev.asf.channels.core;

import java.util.List;
import java.util.UUID;

/** What somebody who wants to decide a gate is shown. */
public sealed interface DecisionOpening {

    /**
     * What a person sees before they decide: the title, the tier, how many points need attention, the link, and the
     * roles for which they can decide.
     */
    record Dialog(UUID gateId, String title, int tier, int attention, String link, List<String> roles)
            implements DecisionOpening {

        public Dialog {
            roles = List.copyOf(roles);
        }
    }

    /** There is no decision for this person. {@code message} tells nothing about the work. */
    record Refused(String message) implements DecisionOpening {}
}
