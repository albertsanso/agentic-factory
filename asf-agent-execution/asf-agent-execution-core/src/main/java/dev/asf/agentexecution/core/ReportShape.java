package dev.asf.agentexecution.core;

/** The type of the report that a run must produce, with its schema. */
public record ReportShape(String type, String version, String schema) {}
