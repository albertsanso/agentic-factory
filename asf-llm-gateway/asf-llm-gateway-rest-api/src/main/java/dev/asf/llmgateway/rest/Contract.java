package dev.asf.llmgateway.rest;

import dev.asf.llmgateway.api.Completion;
import dev.asf.llmgateway.api.CompletionRequest;
import dev.asf.llmgateway.api.ToolCall;
import dev.asf.llmgateway.api.Turn;
import dev.asf.llmgateway.core.domain.model.Message;
import dev.asf.llmgateway.core.domain.model.ModelAnswer;
import dev.asf.llmgateway.core.domain.model.ModelRequest;
import dev.asf.llmgateway.core.domain.model.OfferedTool;
import dev.asf.llmgateway.core.domain.model.ToolReply;

/** Translates between the published types that clients use and those of the domain. */
final class Contract {

    private Contract() {}

    static ModelRequest modelRequest(CompletionRequest request) {
        return new ModelRequest(
                request.runId(),
                request.system(),
                request.conversation().stream().map(Contract::message).toList(),
                request.tools().stream()
                        .map(tool -> new OfferedTool(tool.name(), tool.description(), tool.inputSchema()))
                        .toList(),
                request.outputSchema(),
                request.attempt(),
                Boolean.TRUE.equals(request.mayCompact()));
    }

    static Completion completion(ModelAnswer answer) {
        return new Completion(
                answer.text(),
                answer.toolCalls().stream()
                        .map(call -> new ToolCall(call.id(), call.name(), call.arguments()))
                        .toList(),
                answer.turn(),
                Completion.Outcome.valueOf(answer.outcome().name()),
                answer.model(),
                answer.inputTokens(),
                answer.outputTokens());
    }

    private static Message message(Turn turn) {
        return new Message(
                turn.user(),
                turn.assistant(),
                turn.toolOutputs() == null
                        ? null
                        : turn.toolOutputs().stream()
                                .map(output -> new ToolReply(output.callId(), output.text(), output.error()))
                                .toList());
    }
}
