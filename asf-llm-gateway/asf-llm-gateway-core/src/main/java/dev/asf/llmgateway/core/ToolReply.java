package dev.asf.llmgateway.core;

public record ToolReply(String callId, String text, boolean error) {}
