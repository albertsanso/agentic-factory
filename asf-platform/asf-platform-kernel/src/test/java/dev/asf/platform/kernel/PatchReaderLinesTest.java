package dev.asf.platform.kernel;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The lines of patches that a real {@code git} writes, with the options that {@code SandboxService} uses. */
class PatchReaderLinesTest {

    @TempDir
    Path directory;

    @BeforeEach
    void repository() {
        git("init", "--quiet");
        git("config", "user.name", "Test");
        git("config", "user.email", "test@example.invalid");
    }

    @Test
    void numbersTheLinesOverSeveralHunks() {
        var before = numbered(30);
        write("code.txt", String.join("", before));
        commit();
        var after = new ArrayList<>(before);
        after.set(1, "two\n");
        after.add(20, "inserted\n");
        after.remove(25);
        write("code.txt", String.join("", after));

        var file = read().getFirst();

        assertEquals(
                List.of(new ChangedFile.Line(2, "two"), new ChangedFile.Line(21, "inserted")), file.added());
        assertEquals(
                List.of(new ChangedFile.Line(2, "line 2"), new ChangedFile.Line(25, "line 25")), file.removed());
    }

    @Test
    void showsAMovedFileAsRemovedAndAddedLines() {
        write("old.txt", "one\ntwo\n");
        commit();
        write("new.txt", "one\ntwo\n");
        delete("old.txt");

        var files = read();

        var lines = List.of(new ChangedFile.Line(1, "one"), new ChangedFile.Line(2, "two"));
        assertEquals(lines, files.getFirst().added());
        assertEquals(lines, files.getLast().removed());
    }

    @Test
    void keepsOneCharacterForEachByteOfAnotherEncoding() {
        write("latin.txt", "caf\u00e9\n".getBytes(StandardCharsets.ISO_8859_1));
        commit();
        write("latin.txt", "th\u00e9\n".getBytes(StandardCharsets.ISO_8859_1));

        var file = read().getFirst();

        assertEquals("th\u00e9", file.added().getFirst().text());
        assertEquals("caf\u00e9", file.removed().getFirst().text());
    }

    private static List<String> numbered(int count) {
        var lines = new ArrayList<String>();
        for (int i = 1; i <= count; i++) {
            lines.add("line " + i + "\n");
        }
        return lines;
    }

    private List<ChangedFile> read() {
        git("add", "--all");
        var patch = git("diff", "--cached", "--binary", "--no-color", "--no-ext-diff", "--no-textconv",
                "--no-renames", "--src-prefix=a/", "--dst-prefix=b/", "HEAD");
        return PatchReader.read(Patch.of(patch)).orElseThrow();
    }

    private void commit() {
        git("add", "--all");
        git("commit", "--quiet", "--message", "base");
    }

    private void write(String path, String content) {
        write(path, content.getBytes(StandardCharsets.UTF_8));
    }

    private void write(String path, byte[] content) {
        try {
            Files.write(directory.resolve(path), content);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void delete(String path) {
        try {
            Files.delete(directory.resolve(path));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private byte[] git(String... arguments) {
        var command = new ArrayList<>(List.of("git", "-C", directory.toString()));
        command.addAll(List.of(arguments));
        try {
            var builder = new ProcessBuilder(command).redirectErrorStream(true);
            builder.environment().put("GIT_CONFIG_GLOBAL", "/dev/null");
            builder.environment().put("GIT_CONFIG_NOSYSTEM", "1");
            var process = builder.start();
            var output = process.getInputStream().readAllBytes();
            if (process.waitFor() != 0) {
                throw new IllegalStateException(new String(output, StandardCharsets.UTF_8));
            }
            return output;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }
}
