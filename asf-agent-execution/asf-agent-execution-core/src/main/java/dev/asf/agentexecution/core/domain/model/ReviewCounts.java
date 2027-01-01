package dev.asf.agentexecution.core.domain.model;

/** How many changes that a version wrote were reviewed after an automatic merge, and in how many a defect was found. */
public record ReviewCounts(int reviewed, int defects) {}
