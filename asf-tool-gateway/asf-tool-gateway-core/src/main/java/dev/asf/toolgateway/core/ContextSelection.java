package dev.asf.toolgateway.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Which parts of a repository matter for a run, by fixed rules: the standards of the root, then those of the
 * directories that the change touches or the task names, then the map, then the decision records. The same files,
 * change and task give the same result.
 */
public final class ContextSelection {

    public static final int ROOT_STANDARDS = 1;
    public static final int DIRECTORY_STANDARDS = 2;
    public static final int MAP = 3;
    public static final int DECISION_RECORD = 4;

    /** The standards of a directory: the first of these that it holds. */
    private static final List<String> STANDARDS = List.of("AGENTS.md", "CLAUDE.md");

    private static final Set<String> BUILD_FILES = Set.of(
            "pom.xml", "build.gradle", "build.gradle.kts", "package.json", "go.mod", "Cargo.toml", "pyproject.toml");

    private static final Set<String> DECISION_DIRECTORIES = Set.of("adr", "adrs", "decisions");

    /** A file name that more files share than this says nothing about which of them the task means. */
    private static final int MAX_SHARED_NAME = 10;

    private static final int MAP_DEPTH = 2;

    private ContextSelection() {}

    /** A relevant file and its rank. The map is not among them: see {@link #map}. */
    public record Candidate(String path, int rank) {}

    /** The relevant files in the order of their rank. */
    public static List<Candidate> select(Collection<String> files, Set<String> changed, String task) {
        var tracked = new HashSet<>(files);
        var standards = standards(tracked);
        var selected = new ArrayList<Candidate>();
        var root = standards.get("");
        if (root != null) {
            selected.add(new Candidate(root, ROOT_STANDARDS));
        }
        var named = new HashSet<>(changed);
        named.addAll(namedByTask(tracked, standards.keySet(), task));
        var counts = new HashMap<String, Integer>();
        for (var path : named) {
            // A directory that the task names ends with a slash, so it counts as above itself.
            for (var slash = path.indexOf('/'); slash >= 0; slash = path.indexOf('/', slash + 1)) {
                var directory = path.substring(0, slash);
                if (standards.containsKey(directory)) {
                    counts.merge(directory, 1, Integer::sum);
                }
            }
        }
        counts.keySet().stream()
                .sorted(Comparator.<String>comparingInt(directory -> -counts.get(directory))
                        .thenComparingInt(directory -> -depth(directory))
                        .thenComparing(Comparator.naturalOrder()))
                .forEach(directory -> selected.add(new Candidate(standards.get(directory), DIRECTORY_STANDARDS)));
        tracked.stream()
                .filter(ContextSelection::isDecisionRecord)
                .sorted()
                .forEach(path -> selected.add(new Candidate(path, DECISION_RECORD)));
        return selected;
    }

    /**
     * The directories down to two levels with the number of files below them, and every directory with a build
     * file.
     */
    public static String map(Collection<String> files) {
        var counts = new TreeMap<String, Integer>();
        var builds = new HashMap<String, String>();
        for (var path : files) {
            var depth = 0;
            for (var slash = path.indexOf('/'); slash >= 0; slash = path.indexOf('/', slash + 1)) {
                counts.merge(path.substring(0, slash), 1, Integer::sum);
                depth++;
            }
            var name = name(path);
            if (BUILD_FILES.contains(name)) {
                var directory = depth == 0 ? "" : path.substring(0, path.lastIndexOf('/'));
                builds.merge(directory, name, (one, other) -> one.compareTo(other) < 0
                        ? one + ", " + other
                        : other + ", " + one);
            }
        }
        var map = new StringBuilder("./ (%d files)%s\n".formatted(files.size(), build(builds.get(""))));
        counts.forEach((directory, count) -> {
            if (depth(directory) <= MAP_DEPTH || builds.containsKey(directory)) {
                map.append("%s/ (%d files)%s\n".formatted(directory, count, build(builds.get(directory))));
            }
        });
        return map.toString();
    }

    private static String build(String files) {
        return files == null ? "" : " [" + files + "]";
    }

    /** The standards file of each directory that holds one, by the directory; the root is "". */
    private static Map<String, String> standards(Set<String> files) {
        var standards = new LinkedHashMap<String, String>();
        for (var name : STANDARDS) {
            files.stream()
                    .filter(path -> name(path).equals(name))
                    .forEach(path -> standards.putIfAbsent(
                            path.equals(name) ? "" : path.substring(0, path.length() - name.length() - 1), path));
        }
        return standards;
    }

    private static Set<String> namedByTask(Set<String> files, Set<String> standardsDirectories, String task) {
        var named = new HashSet<String>();
        var byName = new HashMap<String, List<String>>();
        for (var path : files) {
            byName.computeIfAbsent(name(path), _ -> new ArrayList<>()).add(path);
            if (mentions(task, path) && (path.indexOf('/') >= 0 || path.indexOf('.') >= 0)) {
                named.add(path);
            }
        }
        byName.forEach((name, paths) -> {
            if (name.lastIndexOf('.') > 0 && paths.size() <= MAX_SHARED_NAME && mentions(task, name)) {
                named.addAll(paths);
            }
        });
        for (var directory : standardsDirectories) {
            if (!directory.isEmpty() && mentions(task, name(directory))) {
                named.add(directory + "/");
            }
        }
        return named;
    }

    /** Whether the text holds {@code name} on its own, not as part of a longer name. */
    private static boolean mentions(String text, String name) {
        for (var at = text.indexOf(name); at >= 0; at = text.indexOf(name, at + 1)) {
            var end = at + name.length();
            var startsThere = at == 0 || !partOfName(text.charAt(at - 1));
            // A dot goes on with the name only if more of it follows: at the end of a sentence it does not.
            var endsThere = end == text.length()
                    || !partOfName(text.charAt(end))
                            && !(text.charAt(end) == '.'
                                    && end + 1 < text.length()
                                    && partOfName(text.charAt(end + 1)));
            if (startsThere && endsThere) {
                return true;
            }
        }
        return false;
    }

    private static boolean partOfName(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '-';
    }

    private static boolean isDecisionRecord(String path) {
        if (!path.endsWith(".md")) {
            return false;
        }
        var segments = path.split("/");
        for (var i = 0; i < segments.length - 1; i++) {
            if (DECISION_DIRECTORIES.contains(segments[i])) {
                return true;
            }
        }
        return false;
    }

    private static String name(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    private static int depth(String directory) {
        return (int) directory.chars().filter(c -> c == '/').count() + 1;
    }
}
