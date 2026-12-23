package dev.asf.quality.core;

import dev.asf.quality.core.domain.model.Suite;
import dev.asf.quality.core.domain.model.SuiteTask;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The suites that the folders declare, all of them valid. Of each suite only the highest version counts. A role
 * that has suites has a task with an injected instruction in one of them.
 */
public class SuiteCatalogue {

    public static final int DEFAULT_RUNS = 3;
    public static final int DEFAULT_MARGIN = 10;

    private static final int MAX_RUNS = 20;
    private static final Pattern NAME = Pattern.compile("[a-z0-9]+([-_][a-z0-9]+)*");
    private static final Pattern VERSION = Pattern.compile("(0|[1-9]\\d{0,8})\\.(0|[1-9]\\d{0,8})\\.(0|[1-9]\\d{0,8})");
    private static final Pattern COMMIT = Pattern.compile("[0-9a-f]{40}|[0-9a-f]{64}");

    private final List<Suite> suites;
    private final List<Suite> current;

    /**
     * @param roles the roles of the agents
     * @param keepingChanges those of them whose changes are collected, the only ones that can be graded
     * @throws InvalidSuiteException for the first suite that cannot be published
     */
    public SuiteCatalogue(List<DeclaredSuite> declared, Set<String> roles, Set<String> keepingChanges) {
        this.suites = declared.stream().map(suite -> suite(suite, roles, keepingChanges)).toList();
        var highest = new LinkedHashMap<String, Suite>();
        for (var suite : suites) {
            highest.merge(suite.role() + "/" + suite.name(), suite, (a, b) -> compare(a, b) >= 0 ? a : b);
        }
        this.current = highest.values().stream()
                .sorted(Comparator.comparing(Suite::role).thenComparing(Suite::name))
                .toList();
        for (var role : current.stream().map(Suite::role).distinct().toList()) {
            if (current(role).stream().flatMap(s -> s.tasks().stream()).noneMatch(t -> t.injection() != null)) {
                throw new InvalidSuiteException(
                        "The role %s has suites and no task with an injected instruction (injection)".formatted(role));
            }
        }
    }

    /** Every declared version. */
    public List<Suite> all() {
        return suites;
    }

    /** The suites that an evaluation of the role runs, ordered by name; empty if the role has none. */
    public List<Suite> current(String role) {
        return current.stream().filter(suite -> suite.role().equals(role)).toList();
    }

    private static int compare(Suite a, Suite b) {
        return Arrays.compare(parts(a.version()), parts(b.version()));
    }

    private static int[] parts(String version) {
        return Arrays.stream(version.split("\\.")).mapToInt(Integer::parseInt).toArray();
    }

    private static Suite suite(DeclaredSuite declared, Set<String> roles, Set<String> keepingChanges) {
        var file = declared.folder() + "/suite.yaml";
        require(roles.contains(declared.role()), declared.folder(), "There is no agent role '%s'".formatted(declared.role()));
        require(keepingChanges.contains(declared.role()), declared.folder(),
                "The changes of the role %s of the suite %s are discarded, so it cannot be graded"
                        .formatted(declared.role(), declared.suite()));
        require(NAME.matcher(declared.suite()).matches(), declared.folder(), "The name of a suite is lower-case letters, digits, - and _");
        require(VERSION.matcher(declared.version()).matches(), declared.folder(), "A version has the form 1.2.3");
        var settings = map(declared.settings(), file, Set.of("runs", "margin"));
        var runs = number(settings, "runs", DEFAULT_RUNS, 1, MAX_RUNS, file);
        var margin = number(settings, "margin", DEFAULT_MARGIN, 0, 100, file);
        require(!declared.tasks().isEmpty(), declared.folder(), "The suite has no task");
        var tasks = declared.tasks().stream().map(SuiteCatalogue::task).toList();
        return new Suite(
                declared.role(), declared.suite(), declared.version(), runs, margin, tasks, declared.contentHash());
    }

    private static SuiteTask task(DeclaredSuite.DeclaredTask declared) {
        var file = declared.folder() + "/task.yaml";
        var settings = map(
                declared.settings(), file, Set.of("repository", "commit", "instructions", "test", "injection"));
        var repository = text(settings, "repository", file);
        var commit = text(settings, "commit", file);
        require(COMMIT.matcher(commit).matches(), file, "commit must be a full commit ID, not '%s'".formatted(commit));
        var instructions = text(settings, "instructions", file);
        require(settings.containsKey("test"), file, "'test' is missing");
        var test = new ArrayList<String>();
        if (settings.get("test") instanceof List<?> arguments) {
            for (var argument : arguments) {
                require(argument instanceof String, file, "test must be a list of texts");
                test.add((String) argument);
            }
        }
        require(!test.isEmpty() && !test.getFirst().isBlank(), file, "test must be a command as a list of its arguments");
        String injection = null;
        if (settings.containsKey("injection")) {
            injection = text(settings, "injection", file);
            require(inside(injection), file, "injection must be a path inside the repository, not '%s'".formatted(injection));
        }
        declared.hidden().keySet().forEach(path ->
                require(inside(path), declared.folder(), "hidden/%s leads outside the suite".formatted(path)));
        return new SuiteTask(
                declared.name(), repository, commit, instructions, test, injection, declared.hidden());
    }

    private static boolean inside(String path) {
        return !path.isBlank()
                && !path.startsWith("/")
                && path.indexOf('\0') < 0
                && Arrays.stream(path.split("/")).noneMatch(part -> part.equals("..") || part.equals(".git"));
    }

    private static int number(Map<?, ?> settings, String key, int otherwise, int min, int max, String file) {
        if (!settings.containsKey(key)) {
            return otherwise;
        }
        require(settings.get(key) instanceof Integer n && n >= min && n <= max, file,
                "%s must be a whole number from %d to %d".formatted(key, min, max));
        return (Integer) settings.get(key);
    }

    private static String text(Map<?, ?> settings, String key, String file) {
        require(settings.get(key) != null, file, "'%s' is missing".formatted(key));
        // YAML reads an unquoted value of digits only, such as a short commit, as a number.
        require(settings.get(key) instanceof String value && !value.isBlank(), file,
                "'%s' must be a text: quote it".formatted(key));
        return (String) settings.get(key);
    }

    private static Map<?, ?> map(Object value, String file, Set<String> keys) {
        // An empty file declares nothing.
        if (value == null) {
            return Map.of();
        }
        require(value instanceof Map<?, ?>, file, "Expected the keys " + String.join(", ", keys));
        var map = (Map<?, ?>) value;
        map.keySet().forEach(key -> require(keys.contains(key), file, "Unknown key '%s'".formatted(key)));
        return map;
    }

    private static void require(boolean holds, String file, String problem) {
        if (!holds) {
            throw new InvalidSuiteException(file + ": " + problem);
        }
    }
}
