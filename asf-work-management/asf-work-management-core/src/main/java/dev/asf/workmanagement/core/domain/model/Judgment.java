package dev.asf.workmanagement.core.domain.model;

/** What the agent said about a requirement: whether it serves the goal of the iteration, and why. */
public record Judgment(int requirement, boolean servesGoal, String reason) {}
