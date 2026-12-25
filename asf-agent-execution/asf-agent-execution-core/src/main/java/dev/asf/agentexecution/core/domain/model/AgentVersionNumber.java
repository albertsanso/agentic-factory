package dev.asf.agentexecution.core.domain.model;

import java.util.Collection;
import java.util.Comparator;
import java.util.Objects;
import java.util.regex.Pattern;

/** The number of a version of an agent, such as {@code 1.10.0}. Numbers are compared part by part, not as text. */
public record AgentVersionNumber(int major, int minor, int patch) implements Comparable<AgentVersionNumber> {

    /** From this last part up, the numbers are those of versions that people publish without a folder. */
    public static final int FIRST_OF_PORTAL = 1000;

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

    /** Whether a new folder must not have this number. */
    public boolean ofPortal() {
        return patch >= FIRST_OF_PORTAL;
    }

    /** The number for a version that a person bases on this one: {@code 1.3.1000}, or the next of 1.3 that is free. */
    public AgentVersionNumber nextOfPortal(Collection<AgentVersionNumber> taken) {
        var highest = taken.stream()
                .filter(number -> number.major == major && number.minor == minor && number.ofPortal())
                .mapToInt(AgentVersionNumber::patch)
                .max();
        return new AgentVersionNumber(major, minor, highest.isPresent() ? highest.getAsInt() + 1 : FIRST_OF_PORTAL);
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
