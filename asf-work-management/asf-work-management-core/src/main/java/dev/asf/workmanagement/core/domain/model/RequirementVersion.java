package dev.asf.workmanagement.core.domain.model;

import dev.asf.workmanagement.core.PlanningRefusedException;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** A version of a requirement. {@code split} is null while it is not estimated: then it counts as one work item. */
public record RequirementVersion(
        int number, RequirementContent content, Split split, String author, Instant writtenAt) {

    private static final int MAX_TITLE = 200;

    public RequirementVersion {
        Objects.requireNonNull(content, "content must not be null");
        Objects.requireNonNull(author, "author must not be null");
        Objects.requireNonNull(writtenAt, "writtenAt must not be null");
    }

    RequirementVersion with(Split changed) {
        return new RequirementVersion(number, content, changed, author, writtenAt);
    }

    public Optional<AcceptanceCriterion> criterion(String id) {
        return content.criteria().stream().filter(criterion -> criterion.id().equals(id)).findFirst();
    }

    public List<String> criterionIds() {
        return content.criteria().stream().map(AcceptanceCriterion::id).toList();
    }

    /** Whether {@code other} has this criterion too, with the same ID and text, so that its coverage counts there. */
    public boolean sharesCriterion(String id, RequirementVersion other) {
        return criterion(id).isPresent() && criterion(id).equals(other.criterion(id));
    }

    /** A title is one line, as it names pull requests too. */
    static String title(String title, String whose, String subject) {
        var stripped = title == null ? "" : title.strip();
        if (stripped.isEmpty() || stripped.length() > MAX_TITLE || stripped.lines().count() > 1) {
            throw PlanningRefusedException.invalid(
                    "%s needs a title of one line and at most %d characters".formatted(whose, MAX_TITLE), subject);
        }
        return stripped;
    }
}
