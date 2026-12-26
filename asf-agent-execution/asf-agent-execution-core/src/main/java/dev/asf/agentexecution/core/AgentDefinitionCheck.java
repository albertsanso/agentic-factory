package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.AgentRule;
import dev.asf.agentexecution.core.domain.model.AgentVersion;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.ChangePolicy;
import dev.asf.agentexecution.core.domain.model.ProducedType;
import dev.asf.toolgateway.api.ToolCatalogue;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Says whether one definition of an agent is valid, for those of folders and those that people publish. A definition
 * is valid only if its model has a price: without one its calls would count as free against every budget.
 */
public class AgentDefinitionCheck {

    /** The limit of a definition that sets none. */
    public static final int DEFAULT_CALL_LIMIT = 500;

    /** From the least to the most. */
    public static final List<String> EFFORTS = List.of("low", "medium", "high", "xhigh", "max");

    private static final int MIN_CONTEXT_TOKENS = 1_000;
    private static final int MAX_CONTEXT_TOKENS = 50_000;

    private static final String DEFAULT_EFFORT = "high";
    private static final Pattern ROLE = Pattern.compile("[a-z0-9]+([-_][a-z0-9]+)*");

    private final Set<String> pricedModels;
    private final Set<String> externalTools;

    /** For an installation without external tools. */
    public AgentDefinitionCheck(Set<String> pricedModels) {
        this(pricedModels, Set.of());
    }

    /**
     * @param pricedModels the models that have a price
     * @param externalTools the configured tools of external servers, whether or not anybody approved them
     */
    public AgentDefinitionCheck(Set<String> pricedModels, Set<String> externalTools) {
        this.pricedModels = Set.copyOf(pricedModels);
        this.externalTools = Set.copyOf(externalTools);
    }

    /** What is wrong with one setting. {@code setting} is null for what concerns the whole definition. */
    public record Problem(String setting, String message) {}

    /** {@code version} is null if there are problems. */
    public record Result(AgentVersion version, List<Problem> problems) {}

    /** @throws InvalidAgentException with the first problem, if there is one */
    public AgentVersion version(DeclaredAgent agent) {
        var result = check(agent);
        if (!result.problems().isEmpty()) {
            throw new InvalidAgentException(
                    "%s: %s".formatted(agent.folder(), result.problems().getFirst().message()));
        }
        return result.version();
    }

    public Set<String> pricedModels() {
        return pricedModels;
    }

    /** Finds every setting that is wrong, in the order in which they are named here. */
    public Result check(DeclaredAgent agent) {
        var problems = new ArrayList<Problem>();
        var version = version(agent, problems);
        return new Result(problems.isEmpty() ? version : null, List.copyOf(problems));
    }

    private AgentVersion version(DeclaredAgent agent, List<Problem> problems) {
        var number = read(problems, null, () -> {
            if (!ROLE.matcher(agent.role()).matches()) {
                throw new IllegalArgumentException(
                        "'%s' is not a role: lower-case letters, digits, - and _".formatted(agent.role()));
            }
            return AgentVersionNumber.parse(agent.version());
        });
        if (agent.prompt() == null || agent.prompt().isBlank()) {
            problems.add(new Problem("prompt", "There is no prompt"));
        }
        if (agent.settings() == null) {
            problems.add(new Problem(null, "There are no settings, so no model"));
            return null;
        }
        var settings = read(problems, null, () -> map(
                agent.settings(), "model", "effort", "tools", "limits", "rules", "produces", "changes", "context"));
        if (settings == null) {
            return null;
        }
        var model = read(problems, "model", () -> model(settings.get("model")));
        var effort = read(problems, "effort", () -> effort(
                settings.containsKey("effort") ? settings.get("effort") : DEFAULT_EFFORT));
        var tools = read(problems, "tools", () -> {
            var names = strings(settings.get("tools"));
            names.stream().filter(name -> !externalTools.contains(name)).forEach(AgentDefinitionCheck::arguments);
            return names;
        });
        var limit = read(problems, "calls", () ->
                settings.containsKey("limits") ? calls(settings.get("limits")) : DEFAULT_CALL_LIMIT);
        var rules = read(problems, "rules", () -> settings.containsKey("rules")
                ? list(settings.get("rules")).stream().map(this::rule).toList()
                : List.<AgentRule>of());
        var produces = read(problems, "produces", () ->
                settings.containsKey("produces") ? produces(settings.get("produces")) : ProducedType.DEFAULT);
        var changes = read(problems, "changes", () ->
                settings.containsKey("changes") ? changes(settings.get("changes")) : ChangePolicy.COLLECT);
        var context = read(problems, "contextTokens", () ->
                settings.containsKey("context") ? contextTokens(settings.get("context")) : 0);
        if (produces != null && produces.type().equals(ArtifactNames.PLAN) && changes != null && context != null) {
            requirePlanner(changes, context, problems);
        }
        if (model != null && !pricedModels.contains(model)) {
            problems.add(new Problem("model", "There is no price for the model '%s'".formatted(model)));
        }
        return problems.isEmpty()
                ? new AgentVersion(
                        agent.role(), number, model, effort, agent.prompt(), tools, limit, rules, agent.contentHash(),
                        produces, changes, context)
                : null;
    }

    /** Null, having noted the problem, if the setting cannot be read. */
    private static <T> T read(List<Problem> problems, String setting, Supplier<T> value) {
        try {
            return value.get();
        } catch (IllegalArgumentException e) {
            problems.add(new Problem(setting, e.getMessage()));
            return null;
        }
    }

    private static String model(Object value) {
        if (value instanceof String model && !model.isBlank()) {
            return model;
        }
        throw new IllegalArgumentException("There is no model");
    }

    private static String effort(Object value) {
        if (value instanceof String effort && EFFORTS.contains(effort)) {
            return effort;
        }
        throw new IllegalArgumentException("effort must be one of " + String.join(", ", EFFORTS));
    }

    /** A planner builds nothing, and has to have opened its sandbox, which a context pack does, to name a commit. */
    private static void requirePlanner(ChangePolicy changes, int contextTokens, List<Problem> problems) {
        if (changes != ChangePolicy.DISCARD) {
            problems.add(new Problem("changes", "An agent that produces a plan needs 'changes: discard'"));
        }
        if (contextTokens == 0) {
            problems.add(new Problem(
                    "contextTokens", "An agent that produces a plan needs a context pack: 'context.tokens'"));
        }
    }

    private static int contextTokens(Object context) {
        if (map(context, "tokens").get("tokens") instanceof Integer tokens
                && tokens >= MIN_CONTEXT_TOKENS
                && tokens <= MAX_CONTEXT_TOKENS) {
            return tokens;
        }
        throw new IllegalArgumentException("context.tokens must be a whole number from %d to %d"
                .formatted(MIN_CONTEXT_TOKENS, MAX_CONTEXT_TOKENS));
    }

    private static ChangePolicy changes(Object value) {
        return switch (value instanceof String text ? text : "") {
            case "collect" -> ChangePolicy.COLLECT;
            case "discard" -> ChangePolicy.DISCARD;
            default -> throw new IllegalArgumentException("changes must be collect or discard");
        };
    }

    private static Set<String> arguments(String tool) {
        var arguments = ToolCatalogue.ARGUMENTS.get(tool);
        if (arguments == null) {
            throw new IllegalArgumentException("There is no tool '%s'".formatted(tool));
        }
        return arguments;
    }

    private static ProducedType produces(Object value) {
        var produces = map(value, "type", "version");
        if (!(produces.get("type") instanceof String type && !type.isBlank())
                || !(produces.get("version") instanceof String version && !version.isBlank())) {
            throw new IllegalArgumentException("produces needs a 'type' and a 'version', both texts");
        }
        return new ProducedType(type, version);
    }

    private static int calls(Object limits) {
        if (map(limits, "calls").get("calls") instanceof Integer calls && calls > 0) {
            return calls;
        }
        throw new IllegalArgumentException("limits.calls must be a number above zero");
    }

    private AgentRule rule(Object value) {
        var rule = map(value, "tool", "argument", "deny");
        if (!(rule.get("tool") instanceof String tool && rule.get("argument") instanceof String argument)) {
            throw new IllegalArgumentException("A rule needs 'tool', 'argument' and 'deny'");
        }
        // The arguments of an external tool are what its server says, so they are checked when it is offered.
        if (!externalTools.contains(tool) && !arguments(tool).contains(argument)) {
            throw new IllegalArgumentException("The tool '%s' has no argument '%s'".formatted(tool, argument));
        }
        var deny = strings(rule.get("deny"));
        if (deny.isEmpty() || deny.stream().anyMatch(String::isBlank)) {
            throw new IllegalArgumentException("A rule needs at least one pattern, and none may be empty");
        }
        return new AgentRule(tool, argument, deny);
    }

    private static Map<?, ?> map(Object value, String... keys) {
        if (value instanceof Map<?, ?> map) {
            map.keySet().forEach(key -> {
                if (!List.of(keys).contains(key)) {
                    throw new IllegalArgumentException("Unknown key '%s'".formatted(key));
                }
            });
            return map;
        }
        throw new IllegalArgumentException("Expected the keys " + String.join(", ", keys));
    }

    private static List<?> list(Object value) {
        if (value instanceof List<?> list) {
            return list;
        }
        throw new IllegalArgumentException("Expected a list, not " + value);
    }

    private static List<String> strings(Object value) {
        var strings = new ArrayList<String>();
        for (var entry : list(value)) {
            if (!(entry instanceof String text)) {
                throw new IllegalArgumentException("Expected a text, not " + entry);
            }
            strings.add(text);
        }
        return strings;
    }
}
