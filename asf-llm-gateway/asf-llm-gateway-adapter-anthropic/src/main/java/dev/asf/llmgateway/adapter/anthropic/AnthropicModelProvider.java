package dev.asf.llmgateway.adapter.anthropic;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.JsonValue;
import com.anthropic.core.ObjectMappers;
import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicRetryableException;
import com.anthropic.errors.InternalServerException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.errors.SseException;
import com.anthropic.helpers.BetaMessageAccumulator;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaCacheControlEphemeral;
import com.anthropic.models.beta.messages.BetaContentBlock;
import com.anthropic.models.beta.messages.BetaContentBlockParam;
import com.anthropic.models.beta.messages.BetaJsonOutputFormat;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.BetaMessageParam;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.BetaTextBlock;
import com.anthropic.models.beta.messages.BetaTool;
import com.anthropic.models.beta.messages.BetaToolResultBlockParam;
import com.anthropic.models.beta.messages.BetaToolUseBlock;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import dev.asf.llmgateway.core.ModelFailure;
import dev.asf.llmgateway.core.domain.model.Message;
import dev.asf.llmgateway.core.domain.model.ModelAnswer;
import dev.asf.llmgateway.core.domain.model.ModelRequest;
import dev.asf.llmgateway.core.domain.model.ModelRoute;
import dev.asf.llmgateway.core.domain.model.OfferedTool;
import dev.asf.llmgateway.core.domain.model.RequestedTool;
import dev.asf.llmgateway.core.domain.port.ModelProvider;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class AnthropicModelProvider implements ModelProvider {

    private static final Logger log = LoggerFactory.getLogger(AnthropicModelProvider.class);

    private final AnthropicClient client;

    public AnthropicModelProvider(AnthropicClient client) {
        this.client = client;
    }

    @Override
    public ModelAnswer complete(ModelRoute route, ModelRequest request) {
        var message = send(params(route, request));
        var usage = message.usage();
        var inputTokens = usage.inputTokens()
                + usage.cacheReadInputTokens().orElse(0L)
                + usage.cacheCreationInputTokens().orElse(0L);
        log.info(
                "Run {}: {} answered, {} input tokens ({} from the cache) and {} output tokens",
                request.runId(),
                message.model().asString(),
                inputTokens,
                usage.cacheReadInputTokens().orElse(0L),
                usage.outputTokens());
        var outcome = outcome(message);
        var replay = replayable(message.content());
        var toolCalls = outcome == ModelAnswer.Outcome.TOOL_CALLS ? toolCalls(replay) : List.<RequestedTool>of();
        var text = message.content().stream()
                .flatMap(block -> block.text().stream())
                .map(BetaTextBlock::text)
                .collect(Collectors.joining());
        return new ModelAnswer(
                text,
                toolCalls,
                json(BetaMessageParam.ofAssistantOfContentBlockParams(
                        replay.stream().map(BetaContentBlock::toParam).toList())),
                outcome,
                message.model().asString(),
                inputTokens,
                usage.outputTokens());
    }

    /**
     * When a fallback model takes over in the middle of an answer, the thinking and tool calls before that
     * point are void: they must be neither executed nor sent back.
     */
    private static List<BetaContentBlock> replayable(List<BetaContentBlock> content) {
        int fallback = content.size() - 1;
        while (fallback >= 0 && !content.get(fallback).isFallback()) {
            fallback--;
        }
        var blocks = new ArrayList<BetaContentBlock>();
        for (int i = 0; i < content.size(); i++) {
            var block = content.get(i);
            if (i >= fallback || block.isText() || block.isFallback()) {
                blocks.add(block);
            }
        }
        return blocks;
    }

    private static List<RequestedTool> toolCalls(List<BetaContentBlock> content) {
        return content.stream()
                .flatMap(block -> block.toolUse().stream())
                .map(call -> new RequestedTool(call.id(), call.name(), arguments(call)))
                .toList();
    }

    /** Arguments that are not an object become empty, which the tool gateway then rejects. */
    private static Map<String, Object> arguments(BetaToolUseBlock call) {
        var arguments = call._input().convert(new TypeReference<Map<String, Object>>() {});
        return arguments == null ? Map.of() : arguments;
    }

    private static MessageCreateParams params(ModelRoute route, ModelRequest request) {
        var schema = BetaJsonOutputFormat.Schema.builder();
        request.outputSchema().forEach((key, value) -> schema.putAdditionalProperty(key, JsonValue.from(value)));
        var params = MessageCreateParams.builder()
                .model(route.model())
                .maxTokens(route.maxOutputTokens())
                .system(request.system())
                .messages(request.conversation().stream().map(AnthropicModelProvider::message).toList())
                // Every call of the agent loop repeats the whole conversation; caching makes that affordable.
                .cacheControl(BetaCacheControlEphemeral.builder().build())
                .outputConfig(BetaOutputConfig.builder()
                        .effort(BetaOutputConfig.Effort.of(route.effort()))
                        .format(BetaJsonOutputFormat.builder().schema(schema.build()).build())
                        .build())
                // If safety classifiers decline the request, the API retries it on another Claude model.
                .fallbacksDefault()
                .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01);
        request.tools().forEach(tool -> params.addTool(tool(tool)));
        return params.build();
    }

    private static BetaTool tool(OfferedTool spec) {
        var schema = BetaTool.InputSchema.builder();
        spec.inputSchema().forEach((key, value) -> schema.putAdditionalProperty(key, JsonValue.from(value)));
        return BetaTool.builder()
                .name(spec.name())
                .description(spec.description())
                .inputSchema(schema.build())
                // Streams long arguments as they are written. They arrive unvalidated; the tool gateway checks them.
                .eagerInputStreaming(true)
                .build();
    }

    private static BetaMessageParam message(Message turn) {
        if (turn.user() != null) {
            return BetaMessageParam.ofUser(turn.user());
        }
        if (turn.assistant() != null) {
            try {
                return ObjectMappers.jsonMapper().readValue(turn.assistant(), BetaMessageParam.class);
            } catch (JsonProcessingException e) {
                throw new ModelFailure("An earlier answer in the conversation cannot be read", false, e);
            }
        }
        return BetaMessageParam.ofUserOfContentBlockParams(turn.toolOutputs().stream()
                .map(output -> BetaContentBlockParam.ofToolResult(BetaToolResultBlockParam.builder()
                        .toolUseId(output.callId())
                        .content(output.text())
                        .isError(output.error())
                        .build()))
                .toList());
    }

    private static String json(BetaMessageParam message) {
        try {
            return ObjectMappers.jsonMapper().writeValueAsString(message);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Streams, because long answers would otherwise run into HTTP timeouts. */
    private BetaMessage send(MessageCreateParams params) {
        try (var stream = client.beta().messages().createStreaming(params)) {
            var accumulator = BetaMessageAccumulator.create();
            stream.stream().forEach(accumulator::accumulate);
            return accumulator.message();
        } catch (RateLimitException
                | InternalServerException
                | SseException
                | AnthropicIoException
                | AnthropicRetryableException e) {
            throw new ModelFailure("Claude is temporarily unavailable: " + e.getMessage(), true, e);
        } catch (AnthropicException e) {
            throw new ModelFailure("Claude rejected the request: " + e.getMessage(), false, e);
        }
    }

    private static ModelAnswer.Outcome outcome(BetaMessage message) {
        var reason = message.stopReason().orElse(BetaStopReason.END_TURN);
        if (reason.equals(BetaStopReason.REFUSAL)) {
            return ModelAnswer.Outcome.REFUSED;
        }
        if (reason.equals(BetaStopReason.MAX_TOKENS) || reason.equals(BetaStopReason.MODEL_CONTEXT_WINDOW_EXCEEDED)) {
            return ModelAnswer.Outcome.TRUNCATED;
        }
        if (reason.equals(BetaStopReason.TOOL_USE)) {
            return ModelAnswer.Outcome.TOOL_CALLS;
        }
        return ModelAnswer.Outcome.COMPLETED;
    }
}
