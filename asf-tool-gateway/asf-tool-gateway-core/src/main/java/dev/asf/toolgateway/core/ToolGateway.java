package dev.asf.toolgateway.core;

import dev.asf.agentexecution.api.RunGrant;
import dev.asf.toolgateway.core.domain.port.ExternalServers;
import dev.asf.agentexecution.api.ExternalToolGrant;
import dev.asf.agentexecution.api.ToolCallLedger;
import dev.asf.agentexecution.api.ToolCallReport;
import dev.asf.agentexecution.api.ToolCallRequest;
import dev.asf.platform.kernel.CanonicalJson;
import dev.asf.toolgateway.core.domain.model.ArgumentRule;
import dev.asf.toolgateway.core.domain.model.GlobPattern;
import dev.asf.toolgateway.core.domain.model.ToolDefinition;
import dev.asf.toolgateway.core.domain.model.ToolPolicy;
import dev.asf.toolgateway.core.domain.model.ToolResult;
import dev.asf.toolgateway.core.domain.port.Tool;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The only way for an agent to act. Every call is checked against the agent version of its run and admitted by the
 * ledger before it runs, and reported to it when it has ended. What a tool says is marked as untrusted.
 */
public class ToolGateway {

    private static final Logger log = LoggerFactory.getLogger(ToolGateway.class);

    private static final String OUTCOME_UNKNOWN = "The outcome of this call is unknown: it may or may not have"
            + " had an effect. It was not run again. Check before you try again.";
    private static final int REPORT_ATTEMPTS = 3;
    /** The most that goes to an external server with one call, as canonical JSON. */
    private static final int MAX_EXTERNAL_ARGUMENTS = 8_000;

    private final Map<String, Tool> tools;
    private final ToolCallLedger ledger;
    private final Duration retryDelay;
    /** Null in a gateway without external servers. */
    private final ExternalToolWatch watch;
    private final ExternalServers external;
    private final SecureRandom random = new SecureRandom();

    public ToolGateway(List<Tool> tools, Map<String, Set<String>> catalogue, ToolCallLedger ledger) {
        this(tools, catalogue, ledger, Duration.ofMillis(500));
    }

    /**
     * {@code catalogue} names the arguments of each tool; the tools must be exactly those, with exactly these
     * arguments. {@code retryDelay} is the wait before a report is sent again; each further wait is as much
     * longer.
     */
    public ToolGateway(
            List<Tool> tools, Map<String, Set<String>> catalogue, ToolCallLedger ledger, Duration retryDelay) {
        this(tools, catalogue, ledger, retryDelay, null, null);
    }

    /** With external servers, whose tools are offered as the grant of each run says. */
    public ToolGateway(
            List<Tool> tools,
            Map<String, Set<String>> catalogue,
            ToolCallLedger ledger,
            ExternalToolWatch watch,
            ExternalServers external) {
        this(tools, catalogue, ledger, Duration.ofMillis(500), watch, external);
    }

    private ToolGateway(
            List<Tool> tools,
            Map<String, Set<String>> catalogue,
            ToolCallLedger ledger,
            Duration retryDelay,
            ExternalToolWatch watch,
            ExternalServers external) {
        this.watch = watch;
        this.external = external;
        this.tools = tools.stream().collect(Collectors.toMap(t -> t.definition().name(), Function.identity()));
        this.ledger = ledger;
        this.retryDelay = retryDelay;
        check(catalogue);
    }

    private void check(Map<String, Set<String>> catalogue) {
        if (!tools.keySet().equals(catalogue.keySet())) {
            throw new IllegalStateException("The tools %s differ from the catalogue %s"
                    .formatted(new TreeSet<>(tools.keySet()), new TreeSet<>(catalogue.keySet())));
        }
        catalogue.forEach((name, expected) -> {
            var properties = tools.get(name).definition().inputSchema().get("properties");
            var arguments = properties instanceof Map<?, ?> map ? map.keySet() : Set.of();
            if (!arguments.equals(expected)) {
                throw new IllegalStateException("The arguments %s of %s differ from the catalogue %s"
                        .formatted(arguments, name, new TreeSet<>(expected)));
            }
        });
    }

    public List<ToolDefinition> definitions() {
        return tools.values().stream().map(Tool::definition).toList();
    }

    /** Whether the run sees the tool: it is on its list, and an external one is offered to it. */
    public boolean allows(RunGrant grant, String tool) {
        return grant.tools().contains(tool)
                && (tools.containsKey(tool)
                        || offer(grant, tool).map(offer -> offer.digest() != null).orElse(false));
    }

    private static Optional<ExternalToolGrant> offer(RunGrant grant, String tool) {
        return grant.externalTools().stream().filter(offer -> offer.name().equals(tool)).findFirst();
    }

    private static ToolPolicy policy(RunGrant grant) {
        return new ToolPolicy(
                Set.copyOf(grant.tools()),
                grant.callLimit(),
                grant.rules().stream()
                        .map(rule -> new ArgumentRule(
                                rule.tool(), rule.argument(), rule.deny().stream().map(GlobPattern::new).toList()))
                        .toList());
    }

    /**
     * {@code callId} is the ID that the model gave the call, or null. Throws, having run nothing, if the ledger
     * cannot admit the call.
     */
    public ToolResult call(RunGrant grant, String name, Map<String, Object> arguments, String callId) {
        var policy = policy(grant);
        var content = CanonicalJson.write(arguments).getBytes(StandardCharsets.UTF_8);
        // Only external tools have two underscores in a row, so the built-in ones are never looked at here.
        var externalTool = !tools.containsKey(name) && name.contains("__");
        var denial = externalTool
                ? externalDenial(grant, policy, name, arguments, content.length)
                : policy.denial(name, arguments);
        var answer = ledger.admit(new ToolCallRequest(
                grant.runId(),
                grant.attempt(),
                callId,
                name,
                content.length,
                sha256(content),
                denial.orElse(null),
                policy.callLimit()));
        return switch (answer.decision()) {
            case ADMITTED -> run(
                    grant,
                    externalTool
                            ? () -> external.call(serverOf(name), toolOf(name), arguments)
                            : () -> tools.get(name).call(grant, arguments),
                    answer.toolCallId());
            case DENIED -> ToolResult.error(answer.reason());
            case REPLAY -> untrusted(new ToolResult(answer.result(), Boolean.TRUE.equals(answer.error())));
            case UNKNOWN -> ToolResult.error(OUTCOME_UNKNOWN);
        };
    }

    /**
     * Why a call of an external tool may not be made: it is decided before the ledger is asked, so that a denied call
     * is counted and recorded as every other, and a repeated one still gets its first answer.
     */
    private Optional<String> externalDenial(
            RunGrant grant, ToolPolicy policy, String name, Map<String, Object> arguments, int size) {
        var offer = offer(grant, name).orElse(null);
        if (!policy.allows(name) || offer == null) {
            return Optional.of("The tool '%s' is not available to you".formatted(name));
        }
        if (offer.digest() == null) {
            return Optional.of("The tool '%s' is withheld: %s".formatted(name, offer.withheld()));
        }
        if (size > MAX_EXTERNAL_ARGUMENTS) {
            return Optional.of("The arguments have %d bytes, and a call of an external tool may have at most %d"
                    .formatted(size, MAX_EXTERNAL_ARGUMENTS));
        }
        var denied = policy.denial(name, arguments);
        if (denied.isPresent()) {
            return denied;
        }
        if (watch == null) {
            return Optional.of("The tool '%s' cannot be reached: the gateway has no external servers".formatted(name));
        }
        try {
            var now = watch.digestNow(serverOf(name), toolOf(name));
            return now.filter(offer.digest()::equals).isPresent()
                    ? Optional.empty()
                    : Optional.of(("The tool '%s' is withheld: its server changed it, and it waits for approval")
                            .formatted(name));
        } catch (ExternalServerException e) {
            return Optional.of(e.getMessage());
        }
    }

    private static String serverOf(String name) {
        return name.substring(0, name.indexOf("__"));
    }

    private static String toolOf(String name) {
        return name.substring(name.indexOf("__") + 2);
    }

    private ToolResult run(RunGrant grant, Supplier<ToolResult> tool, UUID toolCallId) {
        var start = System.nanoTime();
        ToolResult result = null;
        try {
            result = tool.get();
        } finally {
            report(grant, toolCallId, result, Duration.ofNanos(System.nanoTime() - start));
        }
        return untrusted(result);
    }

    /**
     * Never throws: the tool has run, so its answer must reach the agent. A call that stays unreported is
     * recorded as unknown once its attempt ends. {@code result} is null if the tool broke.
     */
    private void report(RunGrant grant, UUID toolCallId, ToolResult result, Duration duration) {
        var content = result == null ? null : result.text().getBytes(StandardCharsets.UTF_8);
        var report = new ToolCallReport(
                toolCallId,
                grant.runId(),
                grant.attempt(),
                result == null
                        ? ToolCallReport.Outcome.BROKE
                        : result.error() ? ToolCallReport.Outcome.ERROR : ToolCallReport.Outcome.OK,
                duration.toMillis(),
                content == null ? null : (long) content.length,
                content == null ? null : sha256(content),
                result == null ? null : result.text(),
                result == null ? List.of() : result.egress());
        for (int attempt = 1; ; attempt++) {
            try {
                ledger.finish(report);
                return;
            } catch (RuntimeException e) {
                if (attempt == REPORT_ATTEMPTS || !pause(retryDelay.multipliedBy(attempt))) {
                    log.warn("Run {} attempt {}: could not report how a tool call ended: {}",
                            grant.runId(), grant.attempt(), e.toString());
                    return;
                }
            }
        }
    }

    /** Returns false if the thread was interrupted. */
    private static boolean pause(Duration delay) {
        try {
            Thread.sleep(delay);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /** The closing tag holds a random value, so that the text cannot end the marker itself. */
    private ToolResult untrusted(ToolResult result) {
        var nonce = new byte[16];
        random.nextBytes(nonce);
        var tag = "tool-output-" + HexFormat.of().formatHex(nonce);
        return new ToolResult("<%s>\n%s\n</%s>".formatted(tag, result.text(), tag), result.error(), result.egress());
    }

    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
