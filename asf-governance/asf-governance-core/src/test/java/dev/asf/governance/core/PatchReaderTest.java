package dev.asf.governance.core;

import dev.asf.platform.kernel.Patch;
import dev.asf.platform.kernel.PatchReader;
import dev.asf.platform.kernel.PathPattern;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PatchReaderTest {

    @TempDir
    Path directory;

    private GitRepository repository;

    @BeforeEach
    void repository() {
        repository = new GitRepository(directory);
    }

    @Test
    void readsAddedDeletedAndMovedFiles() {
        repository.write("old.txt", "one\ntwo\n").write("gone.txt", "bye\n").commit();
        repository.move("old.txt", "moved/new.txt").delete("gone.txt").write("added.txt", "a\nb\nc\n");

        assertEquals(
                List.of(
                        file("added.txt", false, 3, 0),
                        file("gone.txt", true, 0, 1),
                        file("moved/new.txt", false, 2, 0),
                        file("old.txt", true, 0, 2)),
                read(repository.patch()));
    }

    @Test
    void countsTheChangedLines() {
        repository.write("code.txt", "1\n2\n3\n4\n5\n6\n7\n8\n9\n10\n11\n12").commit();
        repository.write("code.txt", "one\n2\n3\n4\n5\n6\n7\n8\n9\n10\ninserted\n11\ntwelve\n");

        assertEquals(List.of(file("code.txt", false, 3, 2)), read(repository.patch()));
    }

    @Test
    void readsEmptyFiles() {
        repository.write("emptied.txt", "content\n").write("removed.txt", "").commit();
        repository.write("emptied.txt", "").write("created.txt", "").delete("removed.txt");

        assertEquals(
                List.of(
                        file("created.txt", false, 0, 0),
                        file("emptied.txt", false, 0, 1),
                        file("removed.txt", true, 0, 0)),
                read(repository.patch()));
    }

    @Test
    void marksBinaryFiles() {
        repository.write("image.bin", new byte[] {0, 1, 2, 3}).write("gone.bin", new byte[] {0, 9}).commit();
        repository.write("image.bin", new byte[] {0, 4, 5}).write("new.bin", new byte[] {0, 7}).delete("gone.bin");
        repository.write("after.txt", "text\n");

        assertEquals(
                List.of(
                        file("after.txt", false, 1, 0),
                        new Counts("gone.bin", true, true, true, 0, 0),
                        new Counts("image.bin", false, true, true, 0, 0),
                        new Counts("new.bin", false, true, true, 0, 0)),
                read(repository.patch()));
    }

    @Test
    void readsNamesWithSpacesQuotesAndOtherCharacters() {
        repository.commit();
        repository
                .write("with space/a b/c.txt", "x\n")
                .write("say \"hello\".txt", "x\n")
                .write("back\\slash.txt", "x\n")
                .write("tab\there.txt", "x\n")
                .write("käse/日本.md", "x\n")
                .write("a b/a b", "");

        assertEquals(
                List.of("a b/a b", "back\\slash.txt", "käse/日本.md", "say \"hello\".txt", "tab\there.txt",
                        "with space/a b/c.txt"),
                read(repository.patch()).stream().map(Counts::path).toList());
    }

    @Test
    void readsChangedModes() {
        repository.write("run.sh", "echo\n").write("both.sh", "echo\n").commit();
        repository.executable("run.sh").write("both.sh", "echo more\n").executable("both.sh");

        assertEquals(
                List.of(file("both.sh", false, 1, 1), file("run.sh", false, 0, 0)), read(repository.patch()));
    }

    @Test
    void marksSymbolicLinks() {
        repository.write("target.txt", "x\n").write("becomes-link.txt", "x\n").commit();
        repository.link("docs/link.md", "../target.txt").delete("becomes-link.txt");
        repository.link("becomes-link.txt", "target.txt");

        assertEquals(
                List.of(
                        new Counts("becomes-link.txt", false, false, false, 1, 1),
                        new Counts("docs/link.md", false, false, false, 1, 0)),
                read(repository.patch()));
    }

    @Test
    void isNotFooledByContentThatLooksLikeAHeader() {
        repository.write("notes.txt", "-- a/x\n").commit();
        repository.write(
                "notes.txt",
                "diff --git a/.github/ci.yml b/.github/ci.yml\n++ b/x\n@@ -1 +1 @@\nGIT binary patch\n\n");

        assertEquals(List.of(file("notes.txt", false, 5, 1)), read(repository.patch()));
    }

    @Test
    void readsAFileThatIsNotUtf8() {
        repository.write("latin1.txt", "caf\u00e9\nna\u00efve\n".getBytes(StandardCharsets.ISO_8859_1)).commit();
        repository.write("latin1.txt", "caf\u00e9 au lait\nna\u00efve\nd\u00e9j\u00e0\n".getBytes(StandardCharsets.ISO_8859_1));

        assertEquals(List.of(file("latin1.txt", false, 2, 1)), counts(PatchReader.read(repository.patchBytes()).orElseThrow()));
    }

    @Test
    void readsAHunkHeaderThatQuotesALineWithAByteThatLooksLikeALineEnd() {
        // The UTF-8 form of "\u00c5" holds the byte 0x85, which is U+0085 when a byte is a character.
        var before = "class \u00c5lesund {\n" + "  x\n".repeat(10) + "  old\n";
        repository.write("code.txt", before).commit();
        repository.write("code.txt", before.replace("old", "new"));
        var patch = repository.patchBytes();
        assertTrue(new String(patch.bytes(), StandardCharsets.UTF_8).contains("@@ class \u00c5lesund {"));

        assertEquals(List.of(file("code.txt", false, 1, 1)), counts(PatchReader.read(patch).orElseThrow()));
    }

    @Test
    void readsAUtf8PathThatGitDidNotQuote() {
        repository.config("core.quotePath", "false").commit();
        repository.write("k\u00e4se/\u00c5.md", "x\n");

        var files = PatchReader.read(repository.patchBytes()).orElseThrow();

        assertEquals(List.of("k\u00e4se/\u00c5.md"), files.stream().map(dev.asf.platform.kernel.ChangedFile::path).toList());
        assertTrue(new PathPattern("k\u00e4se/**").matches(files.getFirst().path()));
    }

    @Test
    void cannotReadAnUnquotedPathThatIsNotUtf8() throws Exception {
        repository.config("core.quotePath", "false").commit();
        // Java cannot name such a file, the shell can.
        var shell = new ProcessBuilder("sh", "-c", "echo x > \"$(printf 'caf\\351.txt')\"")
                .directory(directory.toFile())
                .inheritIO()
                .start();
        assertEquals(0, shell.waitFor());

        assertTrue(PatchReader.read(repository.patchBytes()).isEmpty());
    }

    @Test
    void readsNoChangeAsNoFile() {
        assertEquals(List.of(), read(""));
    }

    @Test
    void reportsATruncatedOrForeignTextAsUnreadable() {
        repository.write("a.txt", "1\n2\n3\n").write("b.bin", new byte[] {0, 1}).commit();
        repository.write("a.txt", "1\n3\n4\n").write("b.bin", new byte[] {0, 2});
        var patch = repository.patch();
        var lines = patch.lines().toList();

        // Cut after any line, apart from where one file ends and the next starts.
        for (int i = 1; i < lines.size(); i++) {
            var cut = String.join("\n", lines.subList(0, i)) + "\n";
            var whole = lines.get(i).startsWith("diff --git ");
            assertEquals(whole, PatchReader.read(of(cut)).isPresent(), "cut before line " + i + ": " + lines.get(i));
        }
        for (var foreign : List.of(
                patch.substring(0, patch.length() - 1),
                "Some words\n",
                "diff --git a/x b/y\nold mode 100644\nnew mode 100755\n",
                "diff --git a/x b/x\n",
                "diff --git a/x b/x\nsimilarity index 100%\nrename from x\nrename to x\n",
                "diff --git a/x b/x\nindex 1111111..2222222 100644\nBinary files a/x and b/x differ\n",
                "Submodule lib 1111111..2222222:\n",
                patch + "trailing\n")) {
            assertTrue(PatchReader.read(of(foreign)).isEmpty(), foreign);
        }
    }

    /** What these tests compare; the kernel tests cover the lines. */
    private record Counts(String path, boolean deleted, boolean binary, boolean ordinary, int added, int removed) {}

    private static Counts file(String path, boolean deleted, int added, int removed) {
        return new Counts(path, deleted, false, true, added, removed);
    }

    private static List<Counts> read(String patch) {
        return counts(PatchReader.read(of(patch)).orElseThrow(() -> new AssertionError("Unreadable:\n" + patch)));
    }

    private static List<Counts> counts(List<dev.asf.platform.kernel.ChangedFile> files) {
        return files.stream()
                .map(f -> new Counts(f.path(), f.deleted(), f.binary(), f.ordinary(), f.addedLines(), f.removedLines()))
                .toList();
    }

    private static Patch of(String patch) {
        return Patch.of(patch.getBytes(StandardCharsets.UTF_8));
    }
}
