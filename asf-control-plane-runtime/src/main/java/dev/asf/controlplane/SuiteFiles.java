package dev.asf.controlplane;

import dev.asf.quality.core.DeclaredSuite;
import dev.asf.quality.core.InvalidSuiteException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.LoggerFactory;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;

/**
 * Reads {@code <role>/<suite>/<version>/} of a directory: {@code suite.yaml} and one folder per task with
 * {@code task.yaml}, the files of the hidden test under {@code hidden} and the files the agent starts with under
 * {@code repository}. Links are refused, as they could lead outside the suite. The hash of a version covers all its
 * files.
 */
final class SuiteFiles {

    private static final String SUITE = "suite.yaml";
    private static final String TASK = "task.yaml";
    private static final Set<String> TASK_ENTRIES = Set.of(TASK, "hidden", "repository");

    private SuiteFiles() {}

    /** Empty if there is no directory, and the log says so. */
    static List<DeclaredSuite> read(Path directory) throws IOException {
        if (!Files.isDirectory(directory)) {
            LoggerFactory.getLogger(SuiteFiles.class)
                    .info("There are no suites: the directory {} is missing", directory.toAbsolutePath());
            return List.of();
        }
        var declared = new ArrayList<DeclaredSuite>();
        for (var role : folders(directory)) {
            for (var suite : folders(role)) {
                for (var version : folders(suite)) {
                    declared.add(suite(role, suite, version));
                }
            }
        }
        return declared;
    }

    private static DeclaredSuite suite(Path role, Path suite, Path version) throws IOException {
        var files = files(version);
        var tasks = new ArrayList<DeclaredSuite.DeclaredTask>();
        for (var entry : entries(version)) {
            var name = entry.getFileName().toString();
            if (name.equals(SUITE)) {
                continue;
            }
            if (!Files.isDirectory(entry)) {
                throw new InvalidSuiteException(
                        entry + ": a suite version holds " + SUITE + " and one folder per task, and no other files");
            }
            tasks.add(task(entry, name));
        }
        var settings = version.resolve(SUITE);
        if (!Files.isRegularFile(settings)) {
            throw new InvalidSuiteException(settings + ": the file is missing");
        }
        return new DeclaredSuite(
                version.toString(),
                role.getFileName().toString(),
                suite.getFileName().toString(),
                version.getFileName().toString(),
                load(settings),
                tasks,
                hash(files));
    }

    private static DeclaredSuite.DeclaredTask task(Path folder, String name) throws IOException {
        for (var entry : entries(folder)) {
            if (!TASK_ENTRIES.contains(entry.getFileName().toString())) {
                throw new InvalidSuiteException(
                        entry + ": a task holds " + TASK + ", hidden and repository, and nothing else");
            }
        }
        var settings = folder.resolve(TASK);
        if (!Files.isRegularFile(settings)) {
            throw new InvalidSuiteException(settings + ": the file is missing");
        }
        var hidden = folder.resolve("hidden");
        var content = new LinkedHashMap<String, byte[]>();
        if (Files.isDirectory(hidden)) {
            files(hidden).forEach(content::put);
        }
        return new DeclaredSuite.DeclaredTask(folder.toString(), name, load(settings), content);
    }

    private static Object load(Path file) throws IOException {
        try {
            var options = new LoaderOptions();
            options.setAllowDuplicateKeys(false);
            return new Yaml(new SafeConstructor(options)).load(Files.readString(file));
        } catch (YAMLException e) {
            throw new InvalidSuiteException(file + ": " + e.getMessage());
        }
    }

    /** Every file below a folder by its relative path with {@code /}, sorted. */
    private static Map<String, byte[]> files(Path folder) throws IOException {
        var files = new java.util.TreeMap<String, byte[]>();
        try (var walk = Files.walk(folder)) {
            for (var path : walk.toList()) {
                if (Files.isSymbolicLink(path)) {
                    throw new InvalidSuiteException(path + ": a link, which may lead outside the suite, is not allowed");
                }
                if (Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                    var relative = folder.relativize(path).toString().replace(path.getFileSystem().getSeparator(), "/");
                    files.put(relative, Files.readAllBytes(path));
                }
            }
        }
        return files;
    }

    private static List<Path> folders(Path directory) throws IOException {
        return entries(directory).stream().filter(Files::isDirectory).toList();
    }

    /** Sorted, without hidden files. */
    private static List<Path> entries(Path directory) throws IOException {
        var entries = new ArrayList<Path>();
        try (var found = Files.newDirectoryStream(
                directory, entry -> !entry.getFileName().toString().startsWith("."))) {
            found.forEach(entries::add);
        }
        entries.sort(null);
        return entries;
    }

    private static String hash(Map<String, byte[]> files) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            files.forEach((path, content) -> {
                // Lengths, so that no two sets of files run into the same bytes.
                digest.update((path.length() + ":" + path + content.length + ":").getBytes(StandardCharsets.UTF_8));
                digest.update(content);
            });
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
