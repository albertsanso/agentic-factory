package dev.asf.quality.core.domain.model;

/** One criterion of a verification with what it asks for and what was found. */
public record Criterion(String name, String required, String measured, boolean met) {}
