package dev.asf.agentexecution.core.domain.model;

import java.util.Comparator;
import java.util.Objects;
import java.util.regex.Pattern;

/** The number of a version of an agent, such as {@code 1.10.0}. Numbers are compared part by part, not as text. */
public record AgentVersionNumber(int major, int minor, int patch) implements Comparable<AgentVersionNumber> {

    /** Without leading zeros, so that a number has one spelling only. */
    private static final Pattern FORM =
            Pattern.compile("(0|[1-9]\\d{0,8})\\.(0|[1-9]\\d{0,8})\\.(0|[1-9]\\d{0,8})");

    private static final Comparator<AgentVersionNumber> ORDER = Comparator
            .comparingInt(AgentVersionNumber::major)
            .thenComparingInt(AgentVersionNumber::minor)
            .thenComparingInt(AgentVersionNumber::patch);

    public static AgentVersionNumber parse(String text) {
        var matcher = FORM.matcher(Objects.requireNonNull(text, "version must not be null"));
        if (!matcher.matches()) {
            throw new IllegalArgumentException("'%s' is not a version of the form 1.2.3".formatted(text));
        }
        return new AgentVersionNumber(
                Integer.parseInt(matcher.group(1)),
                Integer.parseInt(matcher.group(2)),
                Integer.parseInt(matcher.group(3)));
    }

    @Override
    public int compareTo(AgentVersionNumber other) {
        return ORDER.compare(this, other);
    }

    @Override
    public String toString() {
        return major + "." + minor + "." + patch;
    }
}
