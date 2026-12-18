package dev.asf.agentexecution.api;

/**
 * The type of the report that a run must produce: {@code schema} is the JSON Schema of {@code type} at
 * {@code version}.
 */
public record ReportType(String type, String version, String schema) {}
