package dev.asf.llmgateway.api;

import dev.asf.platform.kernel.RunId;
import java.util.List;
import java.util.Map;

/** {@code outputSchema} is a JSON schema; a {@code COMPLETED} answer is JSON that conforms to it. */
public record CompletionRequest(
        RunId runId, String system, List<Turn> conversation, List<ToolSpec> tools, Map<String, Object> outputSchema) {}
