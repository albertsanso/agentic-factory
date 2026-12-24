package dev.asf.workmanagement.core;

import java.time.Instant;
import java.util.List;

/** A scope that waits for the reader, who can decide for {@code roles}. {@code goal} is what people wrote. */
public record ScopeApproval(
        String project, int iteration, Integer change, String goal, List<String> roles, String submittedBy, Instant submittedAt) {}
