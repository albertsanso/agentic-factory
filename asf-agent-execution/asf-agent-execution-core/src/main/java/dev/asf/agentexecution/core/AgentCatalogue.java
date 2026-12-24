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
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The definitions that the folders of this process declare, all of them valid. A work item that runs a role for
 * the first time gets the highest version of that role among them. A definition is valid only if its model has a
 * price: without one its calls would count as free against every budget.
 */
public class AgentCatalogue {

    /** The limit of a definition that sets none. */
    public static final int DEFAULT_CALL_LIMIT = 500;

    private static final int MIN_CONTEXT_TOKENS = 1_000;
    private static final int MAX_CONTEXT_TOKENS = 50_000;

    private static final String DEFAULT_EFFORT = "high";
    private static final List<String> EFFORTS = List.of("low", "medium", "high", "xhigh", "max");
    private static final Pattern ROLE = Pattern.compile("[a-z0-9]+([-_][a-z0-9]+)*");

    private final List<AgentVersion> versions;

    /**
     * @param pricedModels the models that have a price
     * @throws InvalidAgentException for the first definition that cannot be published
     */
    public AgentCatalogue(List<DeclaredAgent> declared, Set<String> pricedModels) {
        this.versions = declared.stream()
                .map(agent -> {
                    var version = version(agent);
                    if (!pricedModels.contains(version.model())) {
                        throw new InvalidAgentException("%s: There is no price for the model '%s'"
                                .formatted(agent.folder(), version.model()));
                    }
                    return version;
                })
                .toList();
    }

    public List<AgentVersion> versions() {
        return versions;
    }

    public Set<String> roles() {
        return versions.stream().map(AgentVersion::role).collect(Collectors.toUnmodifiableSet());
    }

    public Optional<AgentVersionNumber> highest(String role) {
        return versions.stream()
                .filter(version -> version.role().equals(role))
                .map(AgentVersion::number)
                .max(AgentVersionNumber::compareTo);
    }

    /** The roles whose highest version collects what the agent changes in its sandbox. */
    public Set<String> rolesThatKeepChanges() {
        return roles().stream()
                .filter(role -> versions.stream()
                        .filter(version -> version.role().equals(role))
                        .max(java.util.Comparator.comparing(AgentVersion::number))
                        .orElseThrow()
                        .changes() == ChangePolicy.COLLECT)
                .collect(Collectors.toUnmodifiableSet());
    }

    /** The roles of which every version writes a specification and has its changes discarded. */
    public Set<String> rolesThatSpecify() {
        return roles().stream()
                .filter(role -> ofRole(role).allMatch(AgentCatalogue::specifies))
                .collect(Collectors.toUnmodifiableSet());
    }

    /** The roles of which some version writes a specification, but which are not {@link #rolesThatSpecify}. */
    public Set<String> rolesThatSometimesSpecify() {
        var always = rolesThatSpecify();
        return roles().stream()
                .filter(role -> !always.contains(role))
                .filter(role -> ofRole(role).anyMatch(AgentCatalogue::writesSpecification))
                .collect(Collectors.toUnmodifiableSet());
    }

    /** The roles of which every version writes a plan. */
    public Set<String> rolesThatPlan() {
        return roles().stream()
                .filter(role -> ofRole(role).allMatch(AgentCatalogue::writesPlan))
                .collect(Collectors.toUnmodifiableSet());
    }

    /** The roles of which some version writes a plan, but which are not {@link #rolesThatPlan}. */
    public Set<String> rolesThatSometimesPlan() {
        var always = rolesThatPlan();
        return roles().stream()
                .filter(role -> !always.contains(role))
                .filter(role -> ofRole(role).anyMatch(AgentCatalogue::writesPlan))
                .collect(Collectors.toUnmodifiableSet());
    }

    private static boolean writesPlan(AgentVersion version) {
        return version.produces().type().equals(ArtifactNames.PLAN);
    }

    private Stream<AgentVersion> ofRole(String role) {
        return versions.stream().filter(version -> version.role().equals(role));
    }

    private static boolean specifies(AgentVersion version) {
        return writesSpecification(version) && version.changes() == ChangePolicy.DISCARD;
    }

    private static boolean writesSpecification(AgentVersion version) {
        return version.produces().type().equals(ArtifactNames.SPECIFICATION);
    }

    private static AgentVersion version(DeclaredAgent agent) {
        try {
            if (!ROLE.matcher(agent.role()).matches()) {
                throw new IllegalArgumentException(
                        "'%s' is not a role: lower-case letters, digits, - and _".formatted(agent.role()));
            }
            var number = AgentVersionNumber.parse(agent.version());
            if (agent.prompt() == null || agent.prompt().isBlank()) {
                throw new IllegalArgumentException("There is no prompt");
            }
            if (agent.settings() == null) {
                throw new IllegalArgumentException("There are no settings, so no model");
            }
            var settings = map(agent.settings(), "model", "effort", "tools", "limits", "rules", "produces", "changes",
                    "context");
            if (!(settings.get("model") instanceof String model && !model.isBlank())) {
                throw new IllegalArgumentException("There is no model");
            }
            var effort = settings.containsKey("effort") ? settings.get("effort") : DEFAULT_EFFORT;
            if (!(effort instanceof String level && EFFORTS.contains(level))) {
                throw new IllegalArgumentException("effort must be one of " + String.join(", ", EFFORTS));
            }
            var tools = strings(settings.get("tools"));
            tools.forEach(AgentCatalogue::arguments);
            var limit = settings.containsKey("limits") ? calls(settings.get("limits")) : DEFAULT_CALL_LIMIT;
            var rules = settings.containsKey("rules")
                    ? list(settings.get("rules")).stream().map(AgentCatalogue::rule).toList()
                    : List.<AgentRule>of();
            var produces = settings.containsKey("produces") ? produces(settings.get("produces")) : null;
            var changes = settings.containsKey("changes") ? changes(settings.get("changes")) : ChangePolicy.COLLECT;
            var context = settings.containsKey("context") ? contextTokens(settings.get("context")) : 0;
            if (produces != null && produces.type().equals(ArtifactNames.PLAN)) {
                requirePlanner(changes, context);
            }
            return new AgentVersion(
                    agent.role(), number, model, level, agent.prompt(), tools, limit, rules, agent.contentHash(),
                    produces, changes, context);
        } catch (IllegalArgumentException e) {
            throw new InvalidAgentException("%s: %s".formatted(agent.folder(), e.getMessage()));
        }
    }

    /** A planner builds nothing, and has to have opened its sandbox, which a context pack does, to name a commit. */
    private static void requirePlanner(ChangePolicy changes, int contextTokens) {
        if (changes != ChangePolicy.DISCARD) {
            throw new IllegalArgumentException("An agent that produces a plan needs 'changes: discard'");
        }
        if (contextTokens == 0) {
            throw new IllegalArgumentException("An agent that produces a plan needs a context pack: 'context.tokens'");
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

    private static AgentRule rule(Object value) {
        var rule = map(value, "tool", "argument", "deny");
        if (!(rule.get("tool") instanceof String tool && rule.get("argument") instanceof String argument)) {
            throw new IllegalArgumentException("A rule needs 'tool', 'argument' and 'deny'");
        }
        if (!arguments(tool).contains(argument)) {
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
