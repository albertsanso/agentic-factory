package dev.asf.agentexecution.api;

import java.util.List;

/** Denies a call of {@code tool} whose {@code argument} matches one of the patterns in {@code deny}. */
public record ToolRule(String tool, String argument, List<String> deny) {}
