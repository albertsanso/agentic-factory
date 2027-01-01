package dev.asf.governance.core;

import java.time.Instant;

/** The last use of the switch of automatic merging: who did it, when, and for a lifted stop why. */
public record SwitchDetails(boolean stopped, String actor, Instant at, String reason) {}
