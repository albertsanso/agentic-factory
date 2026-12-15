package dev.asf.changedelivery.core.domain.model;

import dev.asf.changedelivery.core.domain.model.FeedbackKind;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Feedback that was returned to the agents, as it was returned. */
public record FeedbackRecord(UUID id, List<FeedbackKind> kinds, Instant at, String text, boolean countsAsRound) {}
