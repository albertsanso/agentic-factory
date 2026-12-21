package dev.asf.llmgateway.core.domain.model;

import dev.asf.platform.kernel.RunId;
import java.util.List;
import java.util.Map;

/**
 * {@code outputSchema} is a JSON schema; a {@code COMPLETED} answer is JSON that conforms to it. {@code attempt}
 * is null if the caller did not name it. {@code mayCompact} says whether the answer may be a summary of the
 * conversation.
 */
public record ModelRequest(
        RunId runId,
        String system,
        List<Message> conversation,
        List<OfferedTool> tools,
        Map<String, Object> outputSchema,
        Integer attempt,
        boolean mayCompact) {

    public ModelRequest(
            RunId runId,
            String system,
            List<Message> conversation,
            List<OfferedTool> tools,
            Map<String, Object> outputSchema,
            Integer attempt) {
        this(runId, system, conversation, tools, outputSchema, attempt, false);
    }

    public ModelRequest(
            RunId runId,
            String system,
            List<Message> conversation,
            List<OfferedTool> tools,
            Map<String, Object> outputSchema) {
        this(runId, system, conversation, tools, outputSchema, null, false);
    }
}
