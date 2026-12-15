package dev.asf.governance.core;

import dev.asf.governance.core.domain.model.ChangedFile;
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
                        new ChangedFile("gone.bin", true, true, true, 0, 0),
                        new ChangedFile("image.bin", false, true, true, 0, 0),
                        new ChangedFile("new.bin", false, true, true, 0, 0)),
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
                read(repository.patch()).stream().map(ChangedFile::path).toList());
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
                        new ChangedFile("becomes-link.txt", false, false, false, 1, 1),
                        new ChangedFile("docs/link.md", false, false, false, 1, 0)),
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
            assertEquals(whole, PatchReader.read(cut).isPresent(), "cut before line " + i + ": " + lines.get(i));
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
            assertTrue(PatchReader.read(foreign).isEmpty(), foreign);
        }
    }

    private static ChangedFile file(String path, boolean deleted, int added, int removed) {
        return new ChangedFile(path, deleted, false, true, added, removed);
    }

    private static List<ChangedFile> read(String patch) {
        return PatchReader.read(patch).orElseThrow(() -> new AssertionError("Unreadable:\n" + patch));
    }
}
