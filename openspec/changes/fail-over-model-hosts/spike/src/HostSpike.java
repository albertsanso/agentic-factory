import com.anthropic.bedrock.backends.BedrockBackend;
import com.anthropic.bedrock.backends.BedrockMantleBackend;
import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonValue;
import com.anthropic.core.ObjectMappers;
import com.anthropic.helpers.BetaMessageAccumulator;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaCacheControlEphemeral;
import com.anthropic.models.beta.messages.BetaContentBlock;
import com.anthropic.models.beta.messages.BetaContentBlockParam;
import com.anthropic.models.beta.messages.BetaJsonOutputFormat;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.BetaMessageParam;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaTool;
import com.anthropic.models.beta.messages.BetaToolResultBlockParam;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.anthropic.vertex.backends.VertexBackend;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * Answers the two open questions of the spike with real, billed calls: which features of
 * {@code AnthropicModelProvider.params()} each host accepts, and whether a conversation that one host answered
 * replays on another. Arguments are the hosts to try. Writes the answers to {@code spike-results.md}.
 */
public class HostSpike {

    private static final int MAX_OUTPUT_TOKENS = 4_000;

    private record Host(String name, AnthropicClient client, String model) {}

    private record FirstAnswer(Host host, BetaMessageParam turn, String toolUseId, boolean thinking) {}

    private static final Map<String, String> DEFAULT_MODELS = new LinkedHashMap<>();

    static {
        DEFAULT_MODELS.put("anthropic", "claude-opus-5-5");
        DEFAULT_MODELS.put("bedrock-mantle", "anthropic.claude-opus-5-5");
        DEFAULT_MODELS.put("bedrock-runtime", "global.anthropic.claude-opus-5-5");
        DEFAULT_MODELS.put("vertex", "claude-opus-5-5");
    }

    private static final String QUESTION =
            "Three boxes are labelled apples, oranges and mixed, and every label is wrong. Work out which single box"
                    + " to draw one fruit from to label all three correctly. Then, before you answer, record the"
                    + " name of that box with the record tool.";

    private static final AtomicInteger calls = new AtomicInteger();

    public static void main(String[] args) throws IOException {
        if (args.length == 0 || !DEFAULT_MODELS.keySet().containsAll(List.of(args))) {
            System.out.println("Give the hosts to try, out of " + DEFAULT_MODELS.keySet()
                    + ", for example: -Dexec.args=\"anthropic bedrock-mantle vertex\"");
            System.out.println("Nothing was sent.");
            return;
        }
        var report = new StringBuilder();
        var hosts = new ArrayList<Host>();
        for (var name : args) {
            var model = System.getenv()
                    .getOrDefault("SPIKE_MODEL_" + name.toUpperCase().replace('-', '_'), DEFAULT_MODELS.get(name));
            try {
                hosts.add(new Host(name, client(name), model));
                line(report, "- " + name + ": model `" + model + "`");
            } catch (RuntimeException e) {
                line(report, "- " + name + ": not tried, no client: " + reason(e));
            }
        }
        features(report, hosts);
        replay(report, hosts);
        line(report, "\n" + calls.get() + " calls made.");
        var file = Path.of("spike-results.md").toAbsolutePath();
        Files.writeString(file, report);
        System.out.println("\nWritten to " + file);
        // The HTTP clients keep threads alive that would hold the process for 15 seconds.
        System.exit(0);
    }

    private static AnthropicClient client(String host) {
        if (host.equals("anthropic")) {
            return AnthropicOkHttpClient.fromEnv();
        }
        var builder = AnthropicOkHttpClient.builder();
        return switch (host) {
            case "bedrock-mantle" -> builder.backend(BedrockMantleBackend.fromEnv()).build();
            case "bedrock-runtime" -> builder.backend(BedrockBackend.fromEnv()).build();
            case "vertex" -> builder.backend(VertexBackend.fromEnv()).build();
            default -> throw new IllegalArgumentException(host);
        };
    }

    // Task 1.3: each feature on its own, so that one that is refused does not hide another.

    private static void features(StringBuilder report, List<Host> hosts) {
        var features = new LinkedHashMap<String, Consumer<MessageCreateParams.Builder>>();
        features.put("plain call", params -> params.addUserMessage("Say OK."));
        features.put("top-level cache control", params -> params
                .system(longSystemPrompt())
                .addUserMessage("Say OK.")
                .cacheControl(BetaCacheControlEphemeral.builder().build()));
        features.put("effort", params -> params
                .addUserMessage("Say OK.")
                .outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.of("high")).build()));
        features.put("JSON output format", params -> params
                .addUserMessage("Say OK.")
                .outputConfig(BetaOutputConfig.builder().format(jsonFormat()).build()));
        features.put("eager input streaming", params -> params
                .addUserMessage("Record the alphabet ten times over with the record tool.")
                .addTool(tool(true)));
        features.put("server-side fallback", params -> params
                .addUserMessage("Say OK.")
                .fallbacksDefault()
                .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01));

        line(report, "\n## Features per host (task 1.3)\n");
        line(report, "| Feature | " + hosts.stream().map(Host::name).collect(Collectors.joining(" | ")) + " |");
        line(report, "| --- |" + " --- |".repeat(hosts.size()));
        features.forEach((feature, configure) -> {
            var row = new StringBuilder("| " + feature + " |");
            for (var host : hosts) {
                row.append(' ').append(feature(host, feature, configure)).append(" |");
            }
            line(report, row.toString());
        });
    }

    private static String feature(Host host, String feature, Consumer<MessageCreateParams.Builder> configure) {
        try {
            var params = params(host);
            configure.accept(params);
            var built = params.build();
            var chunks = new AtomicInteger();
            var answer = send(host, built, chunks);
            return switch (feature) {
                // Accepted is not enough: the second identical call shows whether anything was cached.
                case "top-level cache control" -> "accepted, "
                        + send(host, built, chunks).usage().cacheReadInputTokens().orElse(0L)
                        + " tokens read from cache on repeat";
                case "JSON output format" -> isJson(text(answer)) ? "accepted, answer is JSON"
                        : "accepted, answer is NOT JSON";
                case "eager input streaming" -> "accepted, arguments in " + chunks.get() + " chunks";
                default -> "accepted";
            };
        } catch (RuntimeException e) {
            return "refused: " + reason(e);
        }
    }

    // Task 1.2: each host answers with thinking and a tool call, and every host continues that conversation.

    private static void replay(StringBuilder report, List<Host> hosts) {
        line(report, "\n## Replay across hosts (task 1.2)\n");
        var answers = new ArrayList<FirstAnswer>();
        for (var host : hosts) {
            try {
                var message = firstCall(host);
                var toolUse = message.content().stream()
                        .flatMap(block -> block.toolUse().stream())
                        .findFirst();
                if (toolUse.isEmpty()) {
                    line(report, "- " + host.name() + " called no tool: its answer is not replayed. Run again.");
                    continue;
                }
                var thinking = message.content().stream().anyMatch(block -> block.isThinking()
                        || block.isRedactedThinking());
                answers.add(new FirstAnswer(host, asSentBack(message), toolUse.get().id(), thinking));
            } catch (RuntimeException e) {
                line(report, "- " + host.name() + " gave no first answer: " + reason(e));
            }
        }
        line(report, "\n| Answered by | Had thinking | Continued by | Result |");
        line(report, "| --- | --- | --- | --- |");
        for (var first : answers) {
            for (var host : hosts) {
                line(report, "| %s | %s | %s | %s |".formatted(
                        first.host().name(),
                        first.thinking() ? "yes" : "NO, proves nothing about signatures",
                        host.name(),
                        continued(first, host)));
            }
        }
    }

    /** With the effort of the agents, which is what makes the model think; without it if the host refuses it. */
    private static BetaMessage firstCall(Host host) {
        try {
            return send(host, params(host)
                    .addUserMessage(QUESTION)
                    .addTool(tool(false))
                    .outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.of("high")).build())
                    .build(), null);
        } catch (RuntimeException e) {
            System.out.println(host.name() + " refused effort, asking without it: " + reason(e));
            return send(host, params(host).addUserMessage(QUESTION).addTool(tool(false)).build(), null);
        }
    }

    private static String continued(FirstAnswer first, Host host) {
        try {
            var result = BetaContentBlockParam.ofToolResult(BetaToolResultBlockParam.builder()
                    .toolUseId(first.toolUseId())
                    .content("Recorded.")
                    .build());
            send(host, params(host)
                    .addUserMessage(QUESTION)
                    .addMessage(first.turn())
                    .addMessage(BetaMessageParam.ofUserOfContentBlockParams(List.of(result)))
                    .addTool(tool(false))
                    .build(), null);
            return "replayed";
        } catch (RuntimeException e) {
            return "refused: " + reason(e);
        }
    }

    /** Through JSON and back, as the gateway and the worker pass a turn to one another. */
    private static BetaMessageParam asSentBack(BetaMessage message) {
        var turn = BetaMessageParam.ofAssistantOfContentBlockParams(
                message.content().stream().map(BetaContentBlock::toParam).toList());
        try {
            var mapper = ObjectMappers.jsonMapper();
            return mapper.readValue(mapper.writeValueAsString(turn), BetaMessageParam.class);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static MessageCreateParams.Builder params(Host host) {
        return MessageCreateParams.builder().model(host.model()).maxTokens(MAX_OUTPUT_TOKENS);
    }

    /** Streams, as the gateway does. {@code chunks}, if given, counts the pieces in which tool arguments came. */
    private static BetaMessage send(Host host, MessageCreateParams params, AtomicInteger chunks) {
        calls.incrementAndGet();
        try (var stream = host.client().beta().messages().createStreaming(params)) {
            var accumulator = BetaMessageAccumulator.create();
            stream.stream().forEach(event -> {
                if (chunks != null) {
                    event.contentBlockDelta()
                            .filter(delta -> delta.delta().isInputJson())
                            .ifPresent(_ -> chunks.incrementAndGet());
                }
                accumulator.accumulate(event);
            });
            return accumulator.message();
        }
    }

    private static BetaTool tool(boolean eager) {
        var tool = BetaTool.builder()
                .name("record")
                .description("Records a text.")
                .inputSchema(BetaTool.InputSchema.builder()
                        .putAdditionalProperty("properties",
                                JsonValue.from(Map.of("text", Map.of("type", "string"))))
                        .putAdditionalProperty("required", JsonValue.from(List.of("text")))
                        .build());
        if (eager) {
            tool.eagerInputStreaming(true);
        }
        return tool.build();
    }

    private static BetaJsonOutputFormat jsonFormat() {
        return BetaJsonOutputFormat.builder()
                .schema(BetaJsonOutputFormat.Schema.builder()
                        .putAdditionalProperty("type", JsonValue.from("object"))
                        .putAdditionalProperty("properties",
                                JsonValue.from(Map.of("answer", Map.of("type", "string"))))
                        .putAdditionalProperty("required", JsonValue.from(List.of("answer")))
                        .putAdditionalProperty("additionalProperties", JsonValue.from(false))
                        .build())
                .build();
    }

    /** Longer than the shortest prefix that is cached, and different in each run of the spike. */
    private static final String LONG_PROMPT = ("Run " + System.nanoTime() + ".\n")
            + "You are a careful assistant who answers briefly and says nothing that was not asked.\n".repeat(600);

    private static String longSystemPrompt() {
        return LONG_PROMPT;
    }

    private static String text(BetaMessage message) {
        return message.content().stream()
                .flatMap(block -> block.text().stream())
                .map(block -> block.text())
                .collect(Collectors.joining());
    }

    private static boolean isJson(String text) {
        try {
            return ObjectMappers.jsonMapper().readTree(text).isObject();
        } catch (IOException e) {
            return false;
        }
    }

    /** One line that fits in a table cell. */
    private static String reason(RuntimeException e) {
        var text = (e.getClass().getSimpleName() + " " + e.getMessage()).replaceAll("\\s+", " ").replace('|', '/');
        return text.length() > 300 ? text.substring(0, 300) + "…" : text;
    }

    private static void line(StringBuilder report, String line) {
        System.out.println(line);
        report.append(line).append('\n');
    }
}
