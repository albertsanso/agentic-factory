package dev.asf.llmgateway.api;

public record ToolOutput(String callId, String text, boolean error) {}
