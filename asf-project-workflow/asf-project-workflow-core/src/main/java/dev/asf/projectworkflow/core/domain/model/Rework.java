package dev.asf.projectworkflow.core.domain.model;

/** Where defects lead: back to {@code stage}, at most {@code maxRounds} times. */
public record Rework(String stage, int maxRounds) {}
