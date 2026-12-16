package dev.asf.controlplane;

import dev.asf.agentexecution.core.DeclaredAgent;
import dev.asf.agentexecution.core.InvalidAgentException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;

/**
 * Reads {@code <role>/<version>/agent.yaml} and {@code prompt.md} for every version of every role. What the
 * files hold is checked by {@code AgentCatalogue}.
 */
final class AgentFiles {

    private static final String SETTINGS = "agent.yaml";
    private static final String PROMPT = "prompt.md";

    private AgentFiles() {}

    static List<DeclaredAgent> read(Path directory) throws IOException {
        if (!Files.isDirectory(directory)) {
            throw new NoSuchFileException(
                    directory.toAbsolutePath().toString(), null, "the directory of the agents is missing");
        }
        var declared = new ArrayList<DeclaredAgent>();
        for (var role : entries(directory)) {
            if (!Files.isDirectory(role)) {
                continue;
            }
            for (var version : entries(role)) {
                // Not skipped: the files of the layout without versions would be left out without a word.
                if (!Files.isDirectory(version)) {
                    throw new InvalidAgentException(
                            "%s: a role holds one folder per version, such as 1.0.0, and no files".formatted(role));
                }
                declared.add(agent(role.getFileName().toString(), version));
            }
        }
        return declared;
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

    private static DeclaredAgent agent(String role, Path folder) throws IOException {
        var settings = content(folder.resolve(SETTINGS));
        var prompt = content(folder.resolve(PROMPT));
        return new DeclaredAgent(
                folder.toString(),
                role,
                folder.getFileName().toString(),
                settings == null ? null : load(folder, new String(settings, StandardCharsets.UTF_8)),
                prompt == null ? null : new String(prompt, StandardCharsets.UTF_8),
                hash(settings, prompt));
    }

    /** Null if there is no such file. */
    private static byte[] content(Path file) throws IOException {
        return Files.exists(file) ? Files.readAllBytes(file) : null;
    }

    private static Object load(Path folder, String text) {
        var options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        try {
            return new Yaml(new SafeConstructor(options)).load(text);
        } catch (YAMLException e) {
            throw new InvalidAgentException("%s: %s: %s".formatted(folder, SETTINGS, e.getMessage()));
        }
    }

    /** Of both files. Each is preceded by its length, so that no content can move from one into the other. */
    private static String hash(byte[] settings, byte[] prompt) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            for (var content : new byte[][] {settings, prompt}) {
                var bytes = content == null ? new byte[0] : content;
                digest.update((bytes.length + ":").getBytes(StandardCharsets.UTF_8));
                digest.update(bytes);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
