package dev.asf.workmanagement.core;

import java.util.Optional;

/** What to change of a requirement besides its versions: null leaves it as it is, and an empty value removes it. */
public record RequirementArrangement(Optional<Integer> priority, String owner, Optional<Integer> parent) {}
