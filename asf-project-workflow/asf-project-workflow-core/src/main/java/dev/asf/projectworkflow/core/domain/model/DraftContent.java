package dev.asf.projectworkflow.core.domain.model;

import java.util.List;

/**
 * The entries of a definition that somebody is editing. They may be incomplete, so a stage can lack its ID or agent, and
 * nothing about them is checked but how many there are. {@code feedbackTo}, {@code iterations} and {@code release} are
 * null if not said.
 */
public record DraftContent(List<Stage> stages, String feedbackTo, IterationRules iterations, ReleaseRules release) {

    public static final int MAX_STAGES = 20;
    public static final int MAX_ROUNDS = 10;
    public static final int MAX_CHARACTERS = 64 * 1024;

    public DraftContent {
        stages = List.copyOf(stages);
    }

    public DraftContent(List<Stage> stages, String feedbackTo, IterationRules iterations) {
        this(stages, feedbackTo, iterations, null);
    }

    /** What is too much about it, or null. */
    public String excess() {
        if (stages.size() > MAX_STAGES) {
            return "A draft has at most %d stages".formatted(MAX_STAGES);
        }
        if (stages.stream()
                .anyMatch(stage -> stage.rework() != null && stage.rework().maxRounds() > MAX_ROUNDS)) {
            return "A stage of a draft has at most %d rework rounds".formatted(MAX_ROUNDS);
        }
        // The text of the records names every entry, so it is never shorter than what is stored of them.
        if (toString().length() > MAX_CHARACTERS) {
            return "A draft holds at most 64 KB";
        }
        return null;
    }
}
