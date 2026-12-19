package dev.asf.llmgateway.api;

import dev.asf.platform.kernel.RunId;
import java.util.List;
import java.util.Map;

/**
 * {@code outputSchema} is a JSON schema; a {@code COMPLETED} answer is JSON that conforms to it. {@code attempt}
 * is that of the claim of the run, so that the transcript of the call lands in the right attempt; a request
 * without one, from an older worker, is answered but leaves no transcript.
 */
public record CompletionRequest(
        RunId runId,
        String system,
        List<Turn> conversation,
        List<ToolSpec> tools,
        Map<String, Object> outputSchema,
        Integer attempt) {

    public CompletionRequest(
            RunId runId,
            String system,
            List<Turn> conversation,
            List<ToolSpec> tools,
            Map<String, Object> outputSchema) {
        this(runId, system, conversation, tools, outputSchema, null);
    }
}
