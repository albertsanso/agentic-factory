package dev.asf.llmgateway.core.model;

public record ToolReply(String callId, String text, boolean error) {}
