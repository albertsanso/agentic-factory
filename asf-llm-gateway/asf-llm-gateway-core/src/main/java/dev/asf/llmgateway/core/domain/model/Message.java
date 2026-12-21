package dev.asf.llmgateway.core.domain.model;

import java.util.List;

/**
 * One entry of a conversation; exactly one field is set. {@code assistant} is the {@link ModelAnswer#turn()}
 * of an earlier answer. Conversations only ever grow: a provider can reject one whose earlier turns changed. A summary is
 * appended like any answer.
 */
public record Message(String user, String assistant, List<ToolReply> toolOutputs) {}
