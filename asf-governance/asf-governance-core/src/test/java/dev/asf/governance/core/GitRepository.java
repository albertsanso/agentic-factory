package dev.asf.governance.core;

import dev.asf.platform.kernel.Patch;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** A real repository, to make the patches that {@code SandboxService} collects. */
class GitRepository {

    private final Path directory;
    private String base;

    GitRepository(Path directory) {
        this.directory = directory;
        git("init", "--quiet");
        git("config", "user.name", "Test");
        git("config", "user.email", "test@example.invalid");
    }

    GitRepository write(String path, String content) {
        return write(path, content.getBytes(StandardCharsets.UTF_8));
    }

    GitRepository write(String path, byte[] content) {
        try {
            var file = directory.resolve(path);
            Files.createDirectories(file.getParent());
            Files.write(file, content);
            return this;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    GitRepository delete(String path) {
        try {
            Files.delete(directory.resolve(path));
            return this;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    GitRepository move(String from, String to) {
        try {
            var target = directory.resolve(to);
            Files.createDirectories(target.getParent());
            Files.move(directory.resolve(from), target);
            return this;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    GitRepository link(String path, String target) {
        try {
            var link = directory.resolve(path);
            Files.createDirectories(link.getParent());
            Files.createSymbolicLink(link, Path.of(target));
            return this;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    GitRepository executable(String path) {
        if (!directory.resolve(path).toFile().setExecutable(true)) {
            throw new IllegalStateException("Cannot make executable: " + path);
        }
        return this;
    }

    /** What the next patch is against. */
    GitRepository commit() {
        git("add", "--all");
        git("commit", "--quiet", "--allow-empty", "--message", "base");
        base = git("rev-parse", "HEAD").strip();
        return this;
    }

    /** With the options of {@code SandboxService}. */
    String patch() {
        return new String(patchBytes().bytes(), StandardCharsets.UTF_8);
    }

    /** The same, byte for byte. */
    Patch patchBytes() {
        git("add", "--all");
        return Patch.of(run(
                "diff", "--cached", "--binary", "--no-color", "--no-ext-diff", "--no-textconv", "--no-renames",
                "--src-prefix=a/", "--dst-prefix=b/", base));
    }

    GitRepository config(String key, String value) {
        git("config", key, value);
        return this;
    }

    private String git(String... arguments) {
        return new String(run(arguments), StandardCharsets.UTF_8);
    }

    private byte[] run(String... arguments) {
        var command = new ArrayList<>(List.of("git", "-C", directory.toString()));
        command.addAll(List.of(arguments));
        try {
            var builder = new ProcessBuilder(command).redirectErrorStream(true);
            builder.environment().put("GIT_CONFIG_GLOBAL", "/dev/null");
            builder.environment().put("GIT_CONFIG_NOSYSTEM", "1");
            var process = builder.start();
            var output = process.getInputStream().readAllBytes();
            if (process.waitFor() != 0) {
                throw new IllegalStateException(
                        String.join(" ", command) + ": " + new String(output, StandardCharsets.UTF_8));
            }
            return output;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }
}
