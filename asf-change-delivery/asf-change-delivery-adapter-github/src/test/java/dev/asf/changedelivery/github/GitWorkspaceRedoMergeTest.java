package dev.asf.changedelivery.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.changedelivery.core.ConflictResolution;
import dev.asf.changedelivery.core.DeliveryRefused;
import dev.asf.changedelivery.core.domain.port.Workspace.Agreed;
import dev.asf.changedelivery.core.domain.port.Workspace.Conflict;
import dev.asf.changedelivery.core.domain.port.Workspace.RedoneMerge;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Merge commits of people that are merged again, in repositories on disk. */
class GitWorkspaceRedoMergeTest {

    private static final GitHubCredential TOKEN = new GitHubCredential("ghs_secretToken123", null);

    @TempDir
    Path root;

    private Path bare;
    private Path work;
    private GitWorkspace workspace;
    private String base;

    private interface Edit {
        void run() throws Exception;
    }

    @BeforeEach
    void repository() throws Exception {
        bare = root.resolve("remote/acme/demo.git");
        work = root.resolve("work");
        Files.createDirectories(bare);
        Files.createDirectories(work);
        git(bare, "init", "--bare", "--quiet", "-b", "main");
        git(work, "init", "--quiet", "-b", "main");
        write("src/A.txt", "1\n2\n3\n4\n5\n6\n7\n");
        write("B.txt", "b\n");
        base = commit();
        workspace = new GitWorkspace("file://" + root.resolve("remote"));
    }

    @Test
    void aMergeThatNobodyEditedIsAsGitMakesIt() throws Exception {
        var branch = on(base, () -> write("src/A.txt", "one\n2\n3\n4\n5\n6\n7\n"));
        var main = on(base, () -> write("src/A.txt", "1\n2\n3\n4\n5\n6\nseven\n"));
        var merge = merge(branch, main, () -> {});

        assertEquals(new RedoneMerge(true, List.of()), redo(branch, main, merge));
        assertTrue(keeps(branch, main, merge));
    }

    @Test
    void aFileThatTheBaseBranchRenamedIsMergedWithoutAPerson() throws Exception {
        var branch = on(base, () -> write("src/A.txt", "one\n2\n3\n4\n5\n6\n7\n"));
        var main = on(base, () -> git(work, "mv", "src/A.txt", "src/Renamed.txt"));
        var merge = merge(branch, main, () -> {});

        assertEquals("one", git(work, "show", merge + ":src/Renamed.txt").lines().findFirst().orElseThrow());
        assertTrue(keeps(branch, main, merge));
    }

    @Test
    void anEditInAMergeWithoutAConflictIsFound() throws Exception {
        var branch = on(base, () -> write("src/A.txt", "one\n2\n3\n4\n5\n6\n7\n"));
        var main = on(base, () -> write("B.txt", "moved\n"));

        assertFalse(keeps(branch, main, merge(branch, main, () -> write("src/A.txt", "ONE\n2\n3\n4\n5\n6\n7\n"))));
        assertFalse(keeps(branch, main, merge(branch, main, () -> write("new.txt", "by a person\n"))));
        assertFalse(keeps(branch, main, merge(branch, main, () -> Files.delete(work.resolve("B.txt")))));
    }

    @Test
    void aConflictHasItsPartsAndTheLinesOfThePerson() throws Exception {
        // Not valid UTF-8, and no end of the last line.
        var branch = on(base, () -> writeLatin1("src/A.txt", "1\n2\n3\ncaf\u00e9\n5\n6\n7"));
        var main = on(base, () -> write("src/A.txt", "1\n2\n3\nfour\n5\n6\n7\n"));
        var merge = merge(branch, main, () -> writeLatin1("src/A.txt", "1\n2\n3\nfour\ncaf\u00e9\n5\n6\n7\n"));

        var redone = redo(branch, main, merge);

        assertTrue(redone.restAsMerged());
        var file = redone.resolved().getFirst();
        assertEquals("src/A.txt", file.path());
        assertEquals(new Agreed(List.of("1", "2", "3")), file.merged().getFirst());
        var conflict = (Conflict) file.merged().get(1);
        assertEquals("caf\u00e9", conflict.branch().getFirst());
        assertEquals("4", conflict.ancestor().getFirst());
        assertEquals("four", conflict.base().getFirst());
        assertEquals(List.of("1", "2", "3", "four", "caf\u00e9", "5", "6", "7"), file.lines());
        assertTrue(ConflictResolution.keepsTheChange(redone));
    }

    @Test
    void aConflictThatIsResolvedOneWayOrTheOther() throws Exception {
        var branch = on(base, () -> write("src/A.txt", "1\n2\n3\nours\n5\n6\n7\n"));
        var main = on(base, () -> {
            write("src/A.txt", "1\n2\n3\ntheirs\n5\n6\n7\n");
            write("B.txt", "moved\n");
        });

        assertTrue(keeps(branch, main, resolve(branch, main, "ours")));
        assertFalse(keeps(branch, main, resolve(branch, main, "theirs")));
        assertFalse(keeps(branch, main, resolve(branch, main, "by a person")));
        // The conflict keeps the change, and another file is edited.
        assertFalse(keeps(branch, main, merge(branch, main, () -> {
            write("src/A.txt", "1\n2\n3\nours\n5\n6\n7\n");
            write("B.txt", "by a person\n");
        })));
        assertFalse(keeps(branch, main, merge(branch, main, () -> Files.delete(work.resolve("src/A.txt")))));
    }

    @Test
    void aFileWithWindowsLineEndsAndWithMarkersOfItsOwn() throws Exception {
        var start = on(base, () -> write("C.txt", "<<<<<<< text\r\n=======\r\nold\r\nend\r\n"));
        var branch = on(start, () -> write("C.txt", "<<<<<<< text\r\n=======\r\nours\r\nend\r\n"));
        var main = on(start, () -> write("C.txt", "<<<<<<< text\r\n=======\r\ntheirs\r\nend\r\n"));
        base = start;

        assertTrue(keeps(branch, main, merge(branch, main, () ->
                write("C.txt", "<<<<<<< text\r\n=======\r\nours\r\ntheirs\r\nend\r\n"))));
        assertFalse(keeps(branch, main, merge(branch, main, () ->
                write("C.txt", "<<<<<<< text\r\n=======\r\ntheirs\r\nend\r\n"))));
    }

    @Test
    void aFileThatOneSideRemovedMustBeAsInTheBranch() throws Exception {
        var removes = on(base, () -> Files.delete(work.resolve("B.txt")));
        var edits = on(base, () -> write("B.txt", "edited\n"));

        assertTrue(keeps(removes, edits, merge(removes, edits, () -> Files.deleteIfExists(work.resolve("B.txt")))));
        assertFalse(keeps(removes, edits, merge(removes, edits, () -> write("B.txt", "edited\n"))));
        assertTrue(keeps(edits, removes, merge(edits, removes, () -> write("B.txt", "edited\n"))));
        assertFalse(keeps(edits, removes, merge(edits, removes, () -> Files.deleteIfExists(work.resolve("B.txt")))));
    }

    @Test
    void aBinaryFileInConflictMustBeAsInTheBranch() throws Exception {
        base = on(base, () -> write("logo.bin", "\0old"));
        var branch = on(base, () -> write("logo.bin", "\0ours"));
        var main = on(base, () -> write("logo.bin", "\0theirs"));

        assertTrue(keeps(branch, main, merge(branch, main, () -> write("logo.bin", "\0ours"))));
        assertFalse(keeps(branch, main, merge(branch, main, () -> write("logo.bin", "\0theirs"))));
    }

    @Test
    void aCommitThatDoesNotExistIsRefusedWithoutTheToken() throws Exception {
        var branch = on(base, () -> write("B.txt", "ours\n"));

        var refused = assertThrows(DeliveryRefused.class, () -> redo(branch, "0".repeat(40), branch));

        assertFalse(refused.getMessage().contains("ghs_secretToken123"));
    }

    @Test
    void aFileInConflictOverTheLimitIsRefused() throws Exception {
        var branch = on(base, () -> write("B.txt", "ours\n"));
        var main = on(base, () -> write("B.txt", "theirs\n"));
        var merge = merge(branch, main, () -> write("B.txt", "ours\n"));
        push(merge);
        var small = new GitWorkspace("file://" + root.resolve("remote"), 3);

        assertThrows(DeliveryRefused.class, () -> small.redoMerge(TOKEN, "acme/demo", branch, main, base, merge));
    }

    private boolean keeps(String branch, String main, String merge) throws Exception {
        return ConflictResolution.keepsTheChange(redo(branch, main, merge));
    }

    private RedoneMerge redo(String branch, String main, String merge) throws Exception {
        push(merge);
        return workspace.redoMerge(TOKEN, "acme/demo", branch, main, base, merge);
    }

    private void push(String commit) throws Exception {
        git(work, "push", "--quiet", "--force", bare.toString(), commit + ":refs/heads/asf/one");
    }

    private String resolve(String branch, String main, String line) throws Exception {
        return merge(branch, main, () -> write("src/A.txt", "1\n2\n3\n" + line + "\n5\n6\n7\n"));
    }

    private String on(String parent, Edit edit) throws Exception {
        git(work, "checkout", "--quiet", "--force", "--detach", parent);
        edit.run();
        return commit();
    }

    /** A person merges {@code main} into {@code branch}, and edits files before the commit. */
    private String merge(String branch, String main, Edit edit) throws Exception {
        git(work, "checkout", "--quiet", "--force", "--detach", branch);
        // It ends with 1 if there are conflicts.
        new ProcessBuilder("git", "-c", "user.name=Alice", "-c", "user.email=alice@example.org",
                        "merge", "--quiet", "--no-ff", "--no-commit", main)
                .directory(work.toFile())
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .start()
                .waitFor();
        edit.run();
        var merge = commit();
        assertEquals(branch + " " + main, git(work, "log", "-1", "--format=%P", merge).strip());
        return merge;
    }

    private String commit() throws Exception {
        git(work, "add", "--all");
        git(work, "-c", "user.name=Alice", "-c", "user.email=alice@example.org", "commit", "--quiet", "-m", "A commit");
        return git(work, "rev-parse", "HEAD").strip();
    }

    private void write(String file, String content) throws Exception {
        Files.createDirectories(work.resolve(file).getParent());
        Files.writeString(work.resolve(file), content);
    }

    private void writeLatin1(String file, String content) throws Exception {
        Files.write(work.resolve(file), content.getBytes(StandardCharsets.ISO_8859_1));
    }

    private static String git(Path directory, String... arguments) throws Exception {
        var command = new ArrayList<String>(List.of("git"));
        command.addAll(List.of(arguments));
        var process = new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true).start();
        var output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor(), () -> String.join(" ", command) + ": " + output);
        return output;
    }
}
