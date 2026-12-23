package dev.asf.controlplane;

import dev.asf.platform.kernel.PathPattern;
import dev.asf.quality.core.domain.model.QualityRules;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;

/** Reads the quality rules. A key that it does not know is an error, so that no rule is silently left out. */
final class QualityFile {

    private static final Pattern DAYS = Pattern.compile("([1-9][0-9]{0,3})d");

    private QualityFile() {}

    static QualityRules read(Path file) {
        var where = file.toAbsolutePath().toString();
        var content = mapping(
                load(file, where), where, Set.of("max-vulnerability-data-age", "dependencies", "tests"),
                Set.of("test-code"));
        var age = content.get("max-vulnerability-data-age") instanceof String text ? DAYS.matcher(text) : null;
        if (age == null || !age.matches()) {
            throw invalid(where, "'max-vulnerability-data-age' must be a number of days, such as 30d");
        }
        var dependencies = mapping(
                content.get("dependencies"), where + ": 'dependencies'", Set.of("registries", "licences"));
        if (!(content.get("tests") instanceof List<?> list)) {
            throw invalid(where, "'tests' must be a list");
        }
        var tests = new ArrayList<QualityRules.TestRule>();
        for (int i = 0; i < list.size(); i++) {
            tests.add(testRule("%s: test rule %d".formatted(where, i + 1), list.get(i)));
        }
        return new QualityRules(
                Duration.ofDays(Integer.parseInt(age.group(1))),
                new QualityRules.Dependencies(
                        new LinkedHashSet<>(texts(dependencies.get("registries"), where, "registries")),
                        new LinkedHashSet<>(texts(dependencies.get("licences"), where, "licences"))),
                tests,
                content.containsKey("test-code") ? patterns(content.get("test-code"), where, "test-code") : List.of());
    }

    private static List<PathPattern> patterns(Object value, String where, String key) {
        var patterns = new ArrayList<PathPattern>();
        for (var text : texts(value, where, key)) {
            try {
                patterns.add(new PathPattern(text));
            } catch (IllegalArgumentException e) {
                throw invalid(where, "'%s': %s".formatted(key, e.getMessage()));
            }
        }
        return patterns;
    }

    private static QualityRules.TestRule testRule(String where, Object value) {
        var content = mapping(value, where, Set.of("paths", "test", "disabled", "assertion"));
        var paths = patterns(content.get("paths"), where, "paths");
        if (paths.isEmpty()) {
            throw invalid(where, "'paths' must name at least one pattern");
        }
        return new QualityRules.TestRule(
                paths,
                pattern(content.get("test"), where, "test"),
                pattern(content.get("disabled"), where, "disabled"),
                pattern(content.get("assertion"), where, "assertion"));
    }

    private static Pattern pattern(Object value, String where, String key) {
        if (!(value instanceof String text) || text.isBlank()) {
            throw invalid(where, "'%s' must be a regular expression".formatted(key));
        }
        try {
            return Pattern.compile(text);
        } catch (PatternSyntaxException e) {
            throw invalid(where, "'%s' is not a regular expression: %s".formatted(key, e.getDescription()));
        }
    }

    private static List<String> texts(Object value, String where, String key) {
        if (!(value instanceof List<?> list)) {
            throw invalid(where, "'%s' must be a list".formatted(key));
        }
        var texts = new ArrayList<String>();
        for (var entry : list) {
            if (!(entry instanceof String text) || text.isBlank()) {
                throw invalid(where, "'%s' must hold texts".formatted(key));
            }
            texts.add(text);
        }
        return texts;
    }

    private static Object load(Path file, String where) {
        String text;
        try {
            text = Files.readString(file);
        } catch (NoSuchFileException e) {
            throw new IllegalStateException("The quality rules %s are missing".formatted(where), e);
        } catch (IOException e) {
            throw new IllegalStateException("The quality rules %s cannot be read: %s".formatted(where, e), e);
        }
        var options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        try {
            return new Yaml(new SafeConstructor(options)).load(text);
        } catch (YAMLException e) {
            throw invalid(where, e.getMessage());
        }
    }

    private static Map<?, ?> mapping(Object value, String where, Set<String> keys) {
        return mapping(value, where, keys, Set.of());
    }

    private static Map<?, ?> mapping(Object value, String where, Set<String> keys, Set<String> optional) {
        if (!(value instanceof Map<?, ?> mapping)) {
            throw invalid(where, "expected the keys " + String.join(", ", keys.stream().sorted().toList()));
        }
        for (var key : mapping.keySet()) {
            if (!keys.contains(key) && !optional.contains(key)) {
                throw invalid(where, "unknown setting '%s'".formatted(key));
            }
        }
        for (var key : keys) {
            if (!mapping.containsKey(key)) {
                throw invalid(where, "'%s' is missing".formatted(key));
            }
        }
        return mapping;
    }

    private static IllegalStateException invalid(String where, String problem) {
        return new IllegalStateException("%s: %s".formatted(where, problem));
    }
}
