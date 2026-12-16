package dev.asf.agentworker.runtime;

import dev.asf.llmgateway.api.Completion;
import dev.asf.llmgateway.api.CompletionRequest;
import dev.asf.llmgateway.api.LlmApi;
import dev.asf.platform.observability.Spans;
import dev.asf.platform.observability.Telemetry;

/** A span for each model call: which model answered and what it used, not what was said. */
class TracedLlmApi implements LlmApi {

    private final LlmApi llm;
    private final Spans spans;

    TracedLlmApi(LlmApi llm, Spans spans) {
        this.llm = llm;
        this.spans = spans;
    }

    @Override
    public Completion complete(CompletionRequest request) {
        try (var span = spans.open(Telemetry.MODEL_CALL_SPAN)) {
            try {
                var completion = llm.complete(request);
                span.set(Telemetry.MODEL, completion.model())
                        .set(Telemetry.INPUT_TOKENS, completion.inputTokens())
                        .set(Telemetry.OUTPUT_TOKENS, completion.outputTokens());
                return completion;
            } catch (RuntimeException e) {
                span.fail(e);
                throw e;
            }
        }
    }
}
