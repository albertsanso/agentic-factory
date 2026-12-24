package dev.asf.projectworkflow.core.domain.model;

import java.util.Objects;
import java.util.regex.Pattern;

/** What names a project for good, in addresses and in the journal. */
public record ProjectKey(String value) {

    public static final int MAX_LENGTH = 40;

    // Before the default key, which it checks.
    private static final Pattern FORM = Pattern.compile("[a-z][a-z0-9]*(-[a-z0-9]+)*");

    /** The project of every repository that no other one names. It is a rule and never stored. */
    public static final ProjectKey DEFAULT = new ProjectKey("default");

    public ProjectKey {
        Objects.requireNonNull(value, "The key of a project must not be null");
        if (value.length() > MAX_LENGTH || !FORM.matcher(value).matches()) {
            throw new IllegalArgumentException(
                    "'%s' is not a key: use lower case letters, digits and single hyphens, starting with a letter, at most %d characters"
                            .formatted(value, MAX_LENGTH));
        }
    }

    public boolean isDefault() {
        return equals(DEFAULT);
    }

    @Override
    public String toString() {
        return value;
    }
}
