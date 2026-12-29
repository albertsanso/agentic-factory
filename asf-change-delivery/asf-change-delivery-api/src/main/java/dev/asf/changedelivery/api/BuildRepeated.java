package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.DomainEvent;
import java.util.List;

/** The failed jobs of the build of {@code commit} of {@code github} are run again. */
public record BuildRepeated(String github, String commit, List<String> checks) implements DomainEvent {}
