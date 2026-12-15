package dev.asf.controlplane;

import dev.asf.governance.core.domain.model.LargeChange;
import dev.asf.governance.core.domain.model.PathPattern;
import dev.asf.governance.core.domain.model.RiskRule;
import dev.asf.governance.core.domain.model.RiskRules;
import dev.asf.platform.kernel.RiskTier;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;

/** Reads the risk rules. A key that it does not know is an error, so that no rule is silently left out. */
final class RiskFile {

    private RiskFile() {}

    static RiskRules read(Path file) {
        var where = file.toAbsolutePath().toString();
        var content = mapping(load(file, where), where, Set.of("default-tier", "large-change", "rules"));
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
        // By its name where it has one, which says more than its position.
        var where = value instanceof Map<?, ?> named && named.get("name") instanceof String name
                ? "%s: rule '%s'".formatted(file, name)
                : "%s: rule %d".formatted(file, position);
        var content = mapping(value, where, Set.of("name", "tier", "paths"));
        if (!(content.get("name") instanceof String name) || name.isBlank()) {
            throw invalid(where, "'name' must be a text");
        }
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

    private static RiskTier tier(Object value, String where, String key) {
        if (value instanceof Integer level
                && level >= RiskTier.LOWEST.level()
                && level <= RiskTier.HIGHEST.level()) {
            return new RiskTier(level);
        }
        throw invalid(where, "'%s' must be a tier from 0 to 3".formatted(key));
    }

    /** A mapping with exactly these keys. */
    private static Map<?, ?> mapping(Object value, String where, Set<String> keys) {
        if (!(value instanceof Map<?, ?> content)) {
            throw invalid(where, "must be a list of keys and values: " + String.join(", ", keys.stream().sorted().toList()));
        }
        for (var key : content.keySet()) {
            if (!keys.contains(key)) {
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

    private static Object load(Path file, String where) {
        String text;
        try {
            text = Files.readString(file);
        } catch (NoSuchFileException e) {
            throw new IllegalStateException("The risk rules %s are missing".formatted(where), e);
        } catch (IOException e) {
            throw new IllegalStateException("The risk rules %s cannot be read: %s".formatted(where, e), e);
        }
        var options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        try {
            return new Yaml(new SafeConstructor(options)).load(text);
        } catch (YAMLException e) {
            throw invalid(where, e.getMessage());
        }
    }

    private static IllegalStateException invalid(String where, String problem) {
        return new IllegalStateException("%s: %s".formatted(where, problem));
    }
}
