package dev.asf.governance.core.domain.model;

import java.util.Comparator;
import java.util.Objects;
import java.util.regex.Pattern;

/** The number of a policy version, such as {@code 1.10.0}. Numbers are compared part by part, not as text. */
public record PolicyVersion(int major, int minor, int patch) implements Comparable<PolicyVersion> {

    /** Without leading zeros, so that a number has one spelling only. */
    private static final Pattern FORM =
            Pattern.compile("(0|[1-9]\\d{0,8})\\.(0|[1-9]\\d{0,8})\\.(0|[1-9]\\d{0,8})");

    private static final Comparator<PolicyVersion> ORDER = Comparator.comparingInt(PolicyVersion::major)
            .thenComparingInt(PolicyVersion::minor)
            .thenComparingInt(PolicyVersion::patch);

    public static PolicyVersion parse(String text) {
        var matcher = FORM.matcher(Objects.requireNonNull(text, "version must not be null"));
        if (!matcher.matches()) {
            throw new IllegalArgumentException("'%s' is not a version of the form 1.2.3".formatted(text));
        }
        return new PolicyVersion(
                Integer.parseInt(matcher.group(1)),
                Integer.parseInt(matcher.group(2)),
                Integer.parseInt(matcher.group(3)));
    }

    @Override
    public int compareTo(PolicyVersion other) {
        return ORDER.compare(this, other);
    }

    @Override
    public String toString() {
        return major + "." + minor + "." + patch;
    }
}
