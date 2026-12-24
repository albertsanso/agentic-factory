package dev.asf.controlplane;

import dev.asf.governance.core.domain.model.LargeChange;
import dev.asf.governance.core.domain.model.Policy;
import dev.asf.governance.core.domain.model.PolicyExample;
import dev.asf.governance.core.domain.model.PolicyVersion;
import dev.asf.governance.core.domain.model.RiskClass;
import dev.asf.governance.core.domain.model.RiskRule;
import dev.asf.governance.core.domain.model.RiskRules;
import dev.asf.platform.kernel.PathPattern;
import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.RiskTier;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;

/**
 * Reads {@code <version>/policy.yaml} and {@code tests.yaml} for every version of the policy. A key that it does not
 * know is an error, so that no rule is silently left out. Whether a version keeps the mandatory rules and passes its
 * own tests is checked when it is published.
 */
final class PolicyFiles {

    private static final String POLICY = "policy.yaml";
    private static final String TESTS = "tests.yaml";

    private PolicyFiles() {}

    /** Empty if the directory holds no version. */
    static List<Policy> read(Path directory) throws IOException {
        if (!Files.isDirectory(directory)) {
            throw new IllegalStateException(
                    "The directory of the policies %s is missing".formatted(directory.toAbsolutePath()));
        }
        var policies = new ArrayList<Policy>();
        for (var entry : entries(directory)) {
            // Not skipped: a policy without a folder of its own would be left out without a word.
            if (!Files.isDirectory(entry)) {
                throw invalid(
                        entry.toAbsolutePath().toString(),
                        "the directory of the policies holds one folder per version, such as 1.0.0, and no files");
            }
            policies.add(policy(entry));
        }
        return policies;
    }

    /** Sorted, without hidden files. */
    private static List<Path> entries(Path directory) throws IOException {
        try (var found = Files.list(directory)) {
            return found.filter(entry -> !entry.getFileName().toString().startsWith("."))
                    .sorted()
                    .toList();
        }
    }

    private static Policy policy(Path folder) {
        PolicyVersion version;
        try {
            version = PolicyVersion.parse(folder.getFileName().toString());
        } catch (IllegalArgumentException e) {
            throw invalid(folder.toAbsolutePath().toString(), e.getMessage());
        }
        var file = folder.resolve(POLICY).toAbsolutePath();
        var where = file.toString();
        var content = mapping(
                load(file), where, Set.of("default-tier", "large-change", "rules", "approvals"), Set.of("risk-classes"));
        var rules = rules(where, content);
        var approvals = approvals(where, content.get("approvals"));
        var classes = classes(where, content);
        var examples = examples(folder.resolve(TESTS).toAbsolutePath());
        try {
            return new Policy(version, rules, approvals, classes, examples);
        } catch (IllegalArgumentException e) {
            throw invalid(where, e.getMessage());
        }
    }

    private static RiskRules rules(String where, Map<?, ?> content) {
        var large = mapping(content.get("large-change"), where + ": 'large-change'", Set.of("lines", "tier"));
        if (!(large.get("lines") instanceof Integer lines) || lines < 1) {
            throw invalid(where + ": 'large-change'", "'lines' must be a whole number above zero");
        }
        if (!(content.get("rules") instanceof List<?> list)) {
            throw invalid(where, "'rules' must be a list");
        }
        var rules = new ArrayList<RiskRule>();
        for (int i = 0; i < list.size(); i++) {
            var rule = rule(where, i + 1, list.get(i));
            if (rules.stream().anyMatch(earlier -> earlier.name().equals(rule.name()))) {
                throw invalid(where, "there are two rules '%s'".formatted(rule.name()));
            }
            rules.add(rule);
        }
        return new RiskRules(
                tier(content.get("default-tier"), where, "default-tier"),
                new LargeChange(lines, tier(large.get("tier"), where + ": 'large-change'", "tier")),
                rules);
    }

    private static RiskRule rule(String file, int position, Object value) {
        var where = named(file, "rule", position, value);
        var content = mapping(value, where, Set.of("name", "tier", "paths"));
        var name = name(content, where);
        if (!(content.get("paths") instanceof List<?> paths) || paths.isEmpty()) {
            throw invalid(where, "'paths' must be a list with at least one pattern");
        }
        var patterns = new ArrayList<PathPattern>();
        for (var path : paths) {
            if (!(path instanceof String text) || text.isBlank() || text.startsWith("/")) {
                throw invalid(where, "a path must be a pattern that does not start with '/': " + path);
            }
            patterns.add(new PathPattern(text));
        }
        return new RiskRule(name, tier(content.get("tier"), where, "tier"), patterns);
    }

    /** The form of the roles is checked by {@link Policy}. */
    private static Map<String, RiskTier> approvals(String file, Object value) {
        var where = file + ": 'approvals'";
        if (!(value instanceof Map<?, ?> content)) {
            throw invalid(where, "must name approver roles, each with the lowest tier from which it is required");
        }
        var approvals = new LinkedHashMap<String, RiskTier>();
        for (var entry : content.entrySet()) {
            if (!(entry.getKey() instanceof String role)) {
                throw invalid(where, "'%s' is not an approver role".formatted(entry.getKey()));
            }
            if (!(entry.getValue() instanceof Integer level) || level < 1 || level > RiskTier.HIGHEST.level()) {
                throw invalid(where, "'%s' must be required from a tier from 1 to 3 on".formatted(role));
            }
            approvals.put(role, new RiskTier(level));
        }
        return approvals;
    }

    /** Empty if the file has none. What a class may ask for is checked by {@link Policy}. */
    private static List<RiskClass> classes(String file, Map<?, ?> policy) {
        if (!policy.containsKey("risk-classes")) {
            return List.of();
        }
        if (!(policy.get("risk-classes") instanceof Map<?, ?> content) || content.isEmpty()) {
            throw invalid(file + ": 'risk-classes'", "must name at least one class, each with what it asks for or {}");
        }
        var classes = new ArrayList<RiskClass>();
        for (var entry : content.entrySet()) {
            var where = "%s: risk class '%s'".formatted(file, entry.getKey());
            var riskClass = mapping(
                    entry.getValue(), where, Set.of(), Set.of("approvals", "specification", "checks"));
            Map<String, RiskTier> approvals =
                    riskClass.containsKey("approvals") ? approvals(where, riskClass.get("approvals")) : Map.of();
            var specification = riskClass.containsKey("specification") ? riskClass.get("specification") : false;
            if (!(specification instanceof Boolean asked)) {
                throw invalid(where, "'specification' must be true or false");
            }
            try {
                classes.add(new RiskClass(String.valueOf(entry.getKey()), approvals, asked, checks(where, riskClass)));
            } catch (IllegalArgumentException e) {
                throw invalid(where, e.getMessage());
            }
        }
        return classes;
    }

    private static Set<QualityCheck> checks(String where, Map<?, ?> riskClass) {
        if (!riskClass.containsKey("checks")) {
            return Set.of();
        }
        var labels = texts(riskClass.get("checks"));
        if (labels == null) {
            throw invalid(where, "'checks' must be a list of checks, such as secrets");
        }
        var checks = EnumSet.noneOf(QualityCheck.class);
        for (var label : labels) {
            checks.add(QualityCheck.of(label)
                    .orElseThrow(() -> invalid(where, "there is no check '%s'".formatted(label))));
        }
        return checks;
    }

    private static List<PolicyExample> examples(Path file) {
        var where = file.toString();
        var content = mapping(load(file), where, Set.of("tests"));
        if (!(content.get("tests") instanceof List<?> list) || list.isEmpty()) {
            throw invalid(where, "'tests' must be a list with at least one example");
        }
        var examples = new ArrayList<PolicyExample>();
        for (int i = 0; i < list.size(); i++) {
            var example = example(where, i + 1, list.get(i));
            if (examples.stream().anyMatch(earlier -> earlier.name().equals(example.name()))) {
                throw invalid(where, "there are two tests '%s'".formatted(example.name()));
            }
            examples.add(example);
        }
        return examples;
    }

    private static PolicyExample example(String file, int position, Object value) {
        var where = named(file, "test", position, value);
        var content = mapping(value, where, Set.of("name", "files", "tier", "approvals"), Set.of("lines", "class"));
        var name = name(content, where);
        var files = texts(content.get("files"));
        if (files == null || files.isEmpty()) {
            throw invalid(where, "'files' must be a list with at least one path");
        }
        int lines = files.size();
        if (content.containsKey("lines")) {
            if (!(content.get("lines") instanceof Integer given) || given < 1) {
                throw invalid(where, "'lines' must be a whole number above zero");
            }
            lines = given;
        }
        var approvals = texts(content.get("approvals"));
        if (approvals == null) {
            throw invalid(where, "'approvals' must be a list of approver roles, or [] for none");
        }
        String riskClass = null;
        if (content.containsKey("class")) {
            if (!(content.get("class") instanceof String text)) {
                throw invalid(where, "'class' must be the name of a risk class");
            }
            riskClass = text;
        }
        return new PolicyExample(
                name, files, lines, riskClass, tier(content.get("tier"), where, "tier"), new HashSet<>(approvals));
    }

    /** Null if the value is not a list of texts. */
    private static List<String> texts(Object value) {
        if (!(value instanceof List<?> list)) {
            return null;
        }
        var texts = new ArrayList<String>();
        for (var item : list) {
            if (!(item instanceof String text) || text.isBlank()) {
                return null;
            }
            texts.add(text);
        }
        return texts;
    }

    /** By its name where it has one, which says more than its position. */
    private static String named(String file, String what, int position, Object value) {
        return value instanceof Map<?, ?> map && map.get("name") instanceof String name
                ? "%s: %s '%s'".formatted(file, what, name)
                : "%s: %s %d".formatted(file, what, position);
    }

    private static String name(Map<?, ?> content, String where) {
        if (!(content.get("name") instanceof String name) || name.isBlank()) {
            throw invalid(where, "'name' must be a text");
        }
        return name;
    }

    private static RiskTier tier(Object value, String where, String key) {
        if (value instanceof Integer level
                && level >= RiskTier.LOWEST.level()
                && level <= RiskTier.HIGHEST.level()) {
            return new RiskTier(level);
        }
        throw invalid(where, "'%s' must be a tier from 0 to 3".formatted(key));
    }

    private static Map<?, ?> mapping(Object value, String where, Set<String> keys) {
        return mapping(value, where, keys, Set.of());
    }

    /** A mapping with exactly these keys, and perhaps some of the {@code optional} ones. */
    private static Map<?, ?> mapping(Object value, String where, Set<String> keys, Set<String> optional) {
        if (!(value instanceof Map<?, ?> content)) {
            throw invalid(
                    where,
                    "must be a list of keys and values: "
                            + String.join(", ", keys.stream().sorted().toList()));
        }
        for (var key : content.keySet()) {
            if (Stream.concat(keys.stream(), optional.stream()).noneMatch(known -> known.equals(key))) {
                throw invalid(where, "unknown setting '%s'".formatted(key));
            }
        }
        for (var key : keys.stream().sorted().toList()) {
            if (!content.containsKey(key)) {
                throw invalid(where, "'%s' is missing".formatted(key));
            }
        }
        return content;
    }

    private static Object load(Path file) {
        String text;
        try {
            text = Files.readString(file);
        } catch (NoSuchFileException e) {
            throw new IllegalStateException("The policy file %s is missing".formatted(file), e);
        } catch (IOException e) {
            throw new IllegalStateException("The policy file %s cannot be read: %s".formatted(file, e), e);
        }
        var options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        try {
            return new Yaml(new SafeConstructor(options)).load(text);
        } catch (YAMLException e) {
            throw invalid(file.toString(), e.getMessage());
        }
    }

    private static IllegalStateException invalid(String where, String problem) {
        return new IllegalStateException("%s: %s".formatted(where, problem));
    }
}
