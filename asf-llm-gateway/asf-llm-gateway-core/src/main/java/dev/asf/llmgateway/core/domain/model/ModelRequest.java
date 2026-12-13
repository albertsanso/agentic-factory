package dev.asf.llmgateway.core.domain.model;

import dev.asf.platform.kernel.RunId;
import java.util.List;
import java.util.Map;

/** {@code outputSchema} is a JSON schema; a {@code COMPLETED} answer is JSON that conforms to it. */
public record ModelRequest(
        RunId runId, String system, List<Message> conversation, List<OfferedTool> tools, Map<String, Object> outputSchema) {}
