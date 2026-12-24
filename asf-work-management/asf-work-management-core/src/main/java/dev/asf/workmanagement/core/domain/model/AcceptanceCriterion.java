package dev.asf.workmanagement.core.domain.model;

import dev.asf.workmanagement.core.PlanningRefusedException;
import java.util.regex.Pattern;

/** How to tell that a requirement is met. Its {@code id} stays with it into specifications and tests. */
public record AcceptanceCriterion(String id, String text) {

    private static final Pattern ID = Pattern.compile("[A-Za-z][A-Za-z0-9._-]{0,19}");
    private static final int MAX_TEXT = 2_000;

    public AcceptanceCriterion {
        id = id == null ? "" : id.strip();
        text = text == null ? "" : text.strip();
        if (!isId(id)) {
            throw PlanningRefusedException.invalid(
                    "'%s' is not the ID of a criterion: use a letter, then letters, digits, dots and hyphens, at most 20"
                            .formatted(id),
                    id);
        }
        if (text.isEmpty() || text.length() > MAX_TEXT) {
            throw PlanningRefusedException.invalid(
                    "The criterion %s needs a text of at most %d characters".formatted(id, MAX_TEXT), id);
        }
    }

    static boolean isId(String text) {
        return ID.matcher(text).matches();
    }
}
