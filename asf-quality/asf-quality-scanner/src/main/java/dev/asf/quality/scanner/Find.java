package dev.asf.quality.scanner;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Searches all tracked files of a checkout for one thing. The files are untrusted: links are not followed, build files
 * are read without entities, and what is searched for is never a pattern nor part of a shell command.
 */
final class Find {

    /** What makes a repository match. */
    sealed interface Criterion {

        record Advisory(String id) implements Criterion {}

        /** @param target the version that is not a match, or empty */
        record Dependency(String ecosystem, String name, String target) implements Criterion {}

        /** @param paths glob patterns of the files to search, or none for all */
        record Text(String text, List<String> paths) implements Criterion {}

        /** @throws IllegalArgumentException if it has not the form of a criterion */
        static Criterion read(String json) {
            JsonNode root;
            try {
                root = new JsonMapper().readTree(json);
            } catch (JacksonException e) {
                throw new IllegalArgumentException("not JSON");
            }
            return switch (root.path("kind").asString("")) {
                case "advisory" -> new Advisory(required(root, "id"));
                case "dependency" -> new Dependency(
                        required(root, "ecosystem"), required(root, "name"), root.path("version").asString(""));
                case "text" -> {
                    var text = required(root, "text");
                    // Git would take each line for a text of its own.
                    if (text.contains("\n")) {
                        throw new IllegalArgumentException("more than one line");
                    }
                    var paths = new ArrayList<String>();
                    root.path("paths").forEach(path -> paths.add(path.asString()));
                    yield new Text(text, paths);
                }
                default -> throw new IllegalArgumentException("unknown kind");
            };
        }

        private static String required(JsonNode node, String field) {
            var value = node.path(field).asString("");
            if (value.isBlank()) {
                throw new IllegalArgumentException("no " + field);
            }
            return value;
        }
    }

    static final int MAX_LISTED = 50;

    private final Scan.Installation installation;
    private final Path repository;
    private final Path work;
    private final Scan scan;

    Find(Scan.Installation installation, Path repository, Path work) {
        this.installation = installation;
        this.repository = repository;
        this.work = work;
        this.scan = new Scan(installation, repository, work, false);
    }

    FindDocument run(Criterion criterion) {
        return switch (criterion) {
            case Criterion.Text text -> text(text);
            case Criterion.Dependency dependency -> dependency(dependency);
            case Criterion.Advisory advisory -> advisory(advisory);
        };
    }

    private FindDocument text(Criterion.Text criterion) {
        var command = new ArrayList<>(List.of(
                "git", "-C", repository.toString(), "grep", "--files-with-matches", "-z", "--fixed-strings", "-e",
                criterion.text(), "--"));
        // With its magic given, a pattern cannot name another.
        criterion.paths().forEach(path -> command.add(":(glob)" + path));
        var matches = new ArrayList<FindDocument.Match>();
        var failed = new ArrayList<Document.Failure>();
        try {
            var process = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            var output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            var exit = process.waitFor();
            // 1 says that nothing matches.
            if (exit > 1) {
                failed.add(new Document.Failure("git grep", "ended with exit code " + exit));
            }
            for (var path : output.split("\0")) {
                if (!path.isEmpty()) {
                    matches.add(new FindDocument.Match(path, "", ""));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
        return document(null, matches, List.of(), failed);
    }

    /** The build files that can be read, with what they name, and those that cannot. */
    private record BuildFile(String path, List<Document.Dependency> dependencies) {}

    private record Read(List<BuildFile> files, List<String> unread) {}

    private Read buildFiles() {
        var tracked = new String(scan.git("ls-files", "-z"), StandardCharsets.UTF_8).split("\0");
        var folders = new HashSet<String>();
        for (var path : tracked) {
            if (BuildFiles.isLock(path)) {
                folders.add(path.substring(0, path.length() - BuildFiles.name(path).length()));
            }
        }
        var files = new ArrayList<BuildFile>();
        var unread = new ArrayList<String>();
        for (var path : tracked) {
            if (BuildFiles.isUnread(path)
                    || BuildFiles.name(path).equals("package.json") && !locked(path, folders)) {
                unread.add(path);
            } else if (BuildFiles.isPom(path) || BuildFiles.isLock(path)) {
                var file = repository.resolve(path);
                if (!inside(file)) {
                    unread.add(path);
                    continue;
                }
                try {
                    var content = Files.readAllBytes(file);
                    var dependencies = new ArrayList<>(Scan.read(path, content));
                    if (BuildFiles.isPom(path)) {
                        dependencies.addAll(BuildFiles.managed(path, content));
                    }
                    files.add(new BuildFile(path, dependencies));
                } catch (IOException | ToolFailure e) {
                    unread.add(path);
                }
            }
        }
        return new Read(files, unread);
    }

    /** Whether a lock file in its folder or one above it names what it needs. */
    private static boolean locked(String path, HashSet<String> folders) {
        var folder = path.substring(0, path.length() - BuildFiles.name(path).length());
        while (!folders.contains(folder)) {
            if (folder.isEmpty()) {
                return false;
            }
            folder = folder.substring(0, folder.lastIndexOf('/', folder.length() - 2) + 1);
        }
        return true;
    }

    /** A regular file of the checkout, not a link nor something below one that leads elsewhere. */
    private boolean inside(Path file) {
        try {
            return Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)
                    && file.toRealPath().startsWith(repository.toRealPath());
        } catch (IOException e) {
            return false;
        }
    }

    private FindDocument dependency(Criterion.Dependency criterion) {
        var read = buildFiles();
        var matches = new ArrayList<FindDocument.Match>();
        for (var file : read.files()) {
            for (var found : file.dependencies()) {
                if (found.ecosystem().equals(criterion.ecosystem())
                        && found.name().equals(criterion.name())
                        && (criterion.target().isEmpty() || !found.version().equals(criterion.target()))) {
                    matches.add(new FindDocument.Match(file.path(), found.name(), found.version()));
                }
            }
        }
        return document(null, matches, read.unread(), List.of());
    }

    private FindDocument advisory(Criterion.Advisory criterion) {
        var read = buildFiles();
        var failed = new ArrayList<Document.Failure>();
        var matches = List.<FindDocument.Match>of();
        String date = null;
        try {
            var copy = Files.createDirectories(work.resolve("copy"));
            var manifests = new ArrayList<String>();
            for (var file : read.files()) {
                var to = copy.resolve(file.path());
                Files.createDirectories(to.getParent());
                Files.copy(repository.resolve(file.path()), to);
                manifests.add(file.path());
            }
            var output = scan.osv(copy, manifests);
            if (output != null) {
                matches = Outputs.advisory(output, criterion.id(), path -> original(copy, path));
            }
            date = Files.readString(installation.date()).strip();
        } catch (ToolFailure e) {
            failed.add(new Document.Failure("osv-scanner", e.getMessage()));
        } catch (IOException e) {
            failed.add(new Document.Failure("osv-scanner", "its files or the date of its data cannot be read"));
        }
        return document(date, matches, read.unread(), failed);
    }

    private static String original(Path copy, String path) {
        return path.startsWith(copy + "/") ? path.substring(copy.toString().length() + 1) : path;
    }

    private static FindDocument document(
            String date, List<FindDocument.Match> matches, List<String> unread, List<Document.Failure> failed) {
        var distinct = List.copyOf(new LinkedHashSet<>(matches));
        return new FindDocument(
                FindDocument.FORMAT,
                date,
                distinct.stream().limit(MAX_LISTED).toList(),
                distinct.size() > MAX_LISTED,
                unread.stream().limit(MAX_LISTED).toList(),
                failed);
    }
}
