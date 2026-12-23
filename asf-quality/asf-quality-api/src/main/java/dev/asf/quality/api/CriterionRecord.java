package dev.asf.quality.api;

/** One criterion that a verification checked: what it asks for and what the factory found. */
public record CriterionRecord(String name, String required, String measured, boolean met) {}
