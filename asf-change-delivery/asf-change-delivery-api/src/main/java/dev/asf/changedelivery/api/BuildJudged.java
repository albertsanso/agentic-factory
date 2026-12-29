package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.DomainEvent;
import java.util.List;

/**
 * The failed build of {@code commit} of {@code github} was judged: {@code state} is {@code FLAKY} or
 * {@code BROKEN}, and {@code repeated} says whether it was run a second time.
 */
public record BuildJudged(String github, String commit, String state, boolean repeated, List<String> checks)
        implements DomainEvent {}
