package dev.asf.llmgateway.core.domain.model;

public record ToolReply(String callId, String text, boolean error) {}
