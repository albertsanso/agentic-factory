package dev.asf.agentexecution.core;

/** One published version with its prompt: all that a folder with it would hold. */
public record VersionDetails(String role, VersionSettings settings, String prompt) {}
