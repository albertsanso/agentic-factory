package dev.asf.changedelivery.github;

import dev.asf.platform.kernel.Patch;
import dev.asf.changedelivery.core.DeliveryRefused;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The rounds after the pull request is open, against bare repositories on disk. */
class GitWorkspaceRoundsTest {

    private static final Instant DATE = Instant.parse("2026-01-02T03:04:05Z");
    private static final GitHubCredential TOKEN = new GitHubCredential("ghs_secretToken123", null);
    private static final String MESSAGE = "Add things\n\nASF-Work-Item: 1\nASF-Run: 2\n";

    @TempDir
    Path root;

    private Path bare;
    private Path work;
    private GitWorkspace workspace;
    /** The base commit, and the head of the branch that the factory pushed first. */
    private String base;
    private String head;

    @BeforeEach
    void repository() throws Exception {
        bare = root.resolve("remote/acme/demo.git");
        work = root.resolve("work");
        Files.createDirectories(bare);
        Files.createDirectories(work);
        git(bare, "init", "--bare", "--quiet", "-b", "main");
        git(work, "init", "--quiet", "-b", "main");
        write("A.txt", "1\n2\n3\n");
        write("B.txt", "b\n");
        git(work, "add", "--all");
        commit("base");
        base = rev("HEAD");
        git(work, "push", "--quiet", bare.toString(), "main");
        workspace = new GitWorkspace("file://" + root.resolve("remote"));
        // The first delivery: the branch holds one commit of the factory.
        var first = patch(base, () -> write("B.txt", "b\nfirst\n"));
        head = workspace.push(TOKEN, "acme/demo", base, first, "asf/one", MESSAGE, DATE);
    }

    private void write(String file, String content) throws IOException {
        var path = work.resolve(file);
        Files.createDirectories(path.getParent());
        Files.writeString(path, content);
    }

    private interface Edit {
        void run() throws Exception;
    }

    /** What the sandbox collects: the edits against {@code from}, staged, as a patch. */
    private Patch patch(String from, Edit edit) throws Exception {
        git(work, "checkout", "--quiet", "--detach", from);
        edit.run();
        git(work, "add", "--all");
        var patch = gitBytes(
                work, "diff", "--cached", "--binary", "--no-color", "--no-ext-diff", "--no-textconv", "--no-renames",
                "--src-prefix=a/", "--dst-prefix=b/", from);
        git(work, "reset", "--quiet", "--hard", from);
        git(work, "clean", "--quiet", "-fd");
        return Patch.of(patch);
    }

    private void commit(String message) throws Exception {
        git(work, "-c", "user.name=Alice", "-c", "user.email=alice@example.org", "commit", "--quiet", "-m", message);
    }

    private String rev(String ref) throws Exception {
        return git(work, "rev-parse", ref).strip();
    }

    private String remote(String ref) throws Exception {
        return git(bare, "rev-parse", ref).strip();
    }

    /** A commit of a person on top of {@code on}, pushed to the branch. */
    private String personPushes(String on, String file, String content) throws Exception {
        git(work, "fetch", "--quiet", bare.toString(), on);
        git(work, "checkout", "--quiet", "--detach", on);
        write(file, content);
        git(work, "add", "--all");
        commit("A fix by a person");
        var sha = rev("HEAD");
        git(work, "push", "--quiet", bare.toString(), sha + ":refs/heads/asf/one");
        return sha;
    }

    private static String git(Path directory, String... arguments) throws Exception {
        return new String(gitBytes(directory, arguments), StandardCharsets.UTF_8);
    }

    private static byte[] gitBytes(Path directory, String... arguments) throws Exception {
        var command = new ArrayList<String>();
        command.add("git");
        command.addAll(List.of(arguments));
        var process = new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true).start();
        var output = process.getInputStream().readAllBytes();
        assertEquals(
                0,
                process.waitFor(),
                () -> String.join(" ", command) + ": " + new String(output, StandardCharsets.UTF_8));
        return output;
    }

    private String tree(String sha) throws Exception {
        return git(bare, "rev-parse", sha + "^{tree}").strip();
    }

    /** The tree that {@code patch} makes of {@code from}. */
    private String treeOf(String from, Patch patch) throws Exception {
        git(work, "fetch", "--quiet", bare.toString());
        git(work, "checkout", "--quiet", "--detach", from);
        var process = new ProcessBuilder("git", "apply", "--index", "--binary", "-").directory(work.toFile()).start();
        process.getOutputStream().write(patch.bytes());
        process.getOutputStream().close();
        assertEquals(0, process.waitFor());
        var tree = git(work, "write-tree").strip();
        git(work, "reset", "--quiet", "--hard", from);
        return tree;
    }

    // ---------------------------------------------------------------- what is the delivered change

    @Test
    void saysWhetherTheHeadIsTheDeliveredChangeOrAlsoMergesWhatPeoplePushed() throws Exception {
        var round = patch(base, () -> write("B.txt", "b\nfirst\nsecond\n"));

        var alone = workspace.update(TOKEN, "acme/demo", "asf/one", base, round, head, null, MESSAGE, DATE);

        assertFalse(alone.merged());
        assertEquals(treeOf(base, round), tree(alone.head()));

        var next = patch(base, () -> write("B.txt", "b\nfirst\nsecond\nthird\n"));
        personPushes(alone.head(), "C.txt", "by a person\n");

        var merged = workspace.update(TOKEN, "acme/demo", "asf/one", base, next, alone.head(), null, MESSAGE, DATE);

        assertTrue(merged.merged());
        assertTrue(!tree(merged.head()).equals(treeOf(base, next)), "the head also holds what the person pushed");
    }

    // ---------------------------------------------------------------- import

    @Test
    void importsTheBranchAsTheChangeAgainstItsMergeBase() throws Exception {
        var person = personPushes(head, "C.txt", "by a person\n");

        var imported = workspace.importBranch(TOKEN, "acme/demo", person, base, base, false);

        assertEquals(base, imported.baseCommit());
        assertFalse(imported.threeWay());
        assertTrue(imported.conflictFiles().isEmpty());
        assertEquals(tree(person), treeOf(base, imported.patch()));
        assertTrue(text(imported.patch()).contains("by a person"));
        assertTrue(text(imported.patch()).contains("first"));
    }

    /** "caf\u00e9" and more lines in ISO 8859-1, which is not valid UTF-8. */
    private static byte[] latin1(String content) {
        return content.getBytes(StandardCharsets.ISO_8859_1);
    }

    private static String text(Patch patch) {
        return new String(patch.bytes(), StandardCharsets.UTF_8);
    }

    private byte[] remoteFile(String sha, String file) throws Exception {
        return gitBytes(bare, "show", sha + ":" + file);
    }

    /** A person commits bytes to the branch. */
    private String personPushesBytes(String on, String file, byte[] content) throws Exception {
        git(work, "fetch", "--quiet", bare.toString(), on);
        git(work, "checkout", "--quiet", "--detach", on);
        Files.write(work.resolve(file), content);
        git(work, "add", "--all");
        commit("A file in Latin-1");
        var sha = rev("HEAD");
        git(work, "push", "--quiet", bare.toString(), sha + ":refs/heads/asf/one");
        return sha;
    }

    @Test
    void aFileThatIsNotUtf8IsImportedAndARoundOnItKeepsItsBytes() throws Exception {
        var content = latin1("caf\u00e9\n\u00c5\n");
        var person = personPushesBytes(head, "latin.txt", content);

        var imported = workspace.importBranch(TOKEN, "acme/demo", person, base, base, false);

        assertEquals(tree(person), treeOf(base, imported.patch()));
        var round = patch(base, () -> {
            git(work, "apply", "--index", "--binary", writePatch(imported.patch()));
            write("B.txt", "b\nfirst\nsecond\n");
        });
        var update = workspace.update(TOKEN, "acme/demo", "asf/one", base, round, person, null, MESSAGE, DATE);

        assertArrayEquals(content, remoteFile(update.head(), "latin.txt"));
    }

    @Test
    void aConflictInAFileThatIsNotUtf8IsImportedWithItsBytes() throws Exception {
        var person = personPushesBytes(head, "A.txt", latin1("1\nby Andr\u00e9\n3\n"));
        git(work, "checkout", "--quiet", "main");
        Files.write(work.resolve("A.txt"), latin1("1\nd\u00e9j\u00e0\n3\n"));
        git(work, "add", "--all");
        commit("moved");
        var moved = rev("HEAD");
        git(work, "push", "--quiet", bare.toString(), "main");

        var imported = workspace.importBranch(TOKEN, "acme/demo", person, moved, base, true);

        assertTrue(imported.threeWay());
        assertEquals(List.of("A.txt"), imported.conflictFiles());
        assertEquals(tree(person), treeOf(base, imported.patch()));
        var resolved = latin1("1\nr\u00e9solu\n3\n");
        var round = patch(moved, () -> {
            Files.write(work.resolve("A.txt"), resolved);
            write("B.txt", "b\nfirst\n");
        });
        var update = workspace.update(TOKEN, "acme/demo", "asf/one", moved, round, person, moved, MESSAGE, DATE);

        assertArrayEquals(resolved, remoteFile(update.head(), "A.txt"));
    }

    @Test
    void importsABranchAtTheLimitAndRefusesOneByteMore() throws Exception {
        var person = personPushes(head, "C.txt", "x".repeat(2000) + "\n");
        var size = workspace.importBranch(TOKEN, "acme/demo", person, base, base, false).patch().size();
        var url = "file://" + root.resolve("remote");

        assertEquals(
                size,
                new GitWorkspace(url, size).importBranch(TOKEN, "acme/demo", person, base, base, false).patch().size());
        var refused = assertThrows(
                DeliveryRefused.class,
                () -> new GitWorkspace(url, size - 1).importBranch(TOKEN, "acme/demo", person, base, base, false));
        assertTrue(refused.getMessage().contains("more than " + (size - 1) + " bytes"), refused.getMessage());
    }

    @Test
    void importsAConflictAgainstTheHeadOfTheBaseBranch() throws Exception {
        var person = personPushes(head, "A.txt", "1\nby a person\n3\n");
        // The base branch moves, and edits the same line.
        git(work, "checkout", "--quiet", "main");
        write("A.txt", "1\ntwo\n3\n");
        git(work, "add", "--all");
        commit("moved");
        var moved = rev("HEAD");
        git(work, "push", "--quiet", bare.toString(), "main");

        var imported = workspace.importBranch(TOKEN, "acme/demo", person, moved, base, true);

        assertEquals(moved, imported.baseCommit());
        assertTrue(imported.threeWay());
        assertEquals(List.of("A.txt"), imported.conflictFiles());
        // It is the change of the branch, which the sandbox merges into the moved base.
        assertTrue(text(imported.patch()).contains("by a person"));
        assertEquals(tree(person), treeOf(base, imported.patch()));
    }

    @Test
    void importsABranchIntoWhichPeopleMergedTheBaseBranch() throws Exception {
        git(work, "checkout", "--quiet", "main");
        write("D.txt", "from main\n");
        git(work, "add", "--all");
        commit("moved");
        var moved = rev("HEAD");
        git(work, "push", "--quiet", bare.toString(), "main");
        // A person merges main into the branch.
        git(work, "fetch", "--quiet", bare.toString(), head);
        git(work, "checkout", "--quiet", "--detach", head);
        git(work, "-c", "user.name=Alice", "-c", "user.email=alice@example.org", "merge", "--quiet", "--no-ff", "-m", "Merge main", moved);
        var merged = rev("HEAD");
        git(work, "push", "--quiet", bare.toString(), merged + ":refs/heads/asf/one");

        var imported = workspace.importBranch(TOKEN, "acme/demo", merged, moved, moved, false);

        assertEquals(moved, imported.baseCommit());
        assertFalse(text(imported.patch()).contains("from main"));
        assertEquals(tree(merged), treeOf(moved, imported.patch()));
    }

    // ---------------------------------------------------------------- update

    @Test
    void aRoundAddsOneCommitOnTopOfTheImportedHead() throws Exception {
        var imported = workspace.importBranch(TOKEN, "acme/demo", head, base, base, false);
        var round = patch(base, () -> {
            git(work, "apply", "--index", "--binary", imported.patch().size() == 0 ? "/dev/null" : writePatch(imported.patch()));
            write("B.txt", "b\nfirst\nsecond\n");
        });

        var update = workspace.update(TOKEN, "acme/demo", "asf/one", base, round, head, null, MESSAGE, DATE);

        assertEquals(1, update.made().size());
        assertEquals(update.head(), remote("refs/heads/asf/one"));
        assertEquals(head, remote(update.head() + "^"));
        assertEquals("b\nfirst\nsecond\n", git(bare, "show", update.head() + ":B.txt"));
        assertEquals("asf[bot]", git(bare, "log", "-1", "--format=%an", update.head()).strip());
        assertEquals(MESSAGE, git(bare, "log", "-1", "--format=%B", update.head()).stripTrailing() + "\n");
    }

    private String writePatch(Patch patch) throws IOException {
        var file = root.resolve("imported.patch");
        Files.write(file, patch.bytes());
        return file.toString();
    }

    @Test
    void theSameRoundBuildsTheSameCommitAndAPushThatHappenedBeforeACrashIsAdopted() throws Exception {
        var round = patch(base, () -> write("B.txt", "b\nfirst\nsecond\n"));
        var first = workspace.update(TOKEN, "acme/demo", "asf/one", base, round, head, null, MESSAGE, DATE);

        var again = workspace.update(TOKEN, "acme/demo", "asf/one", base, round, head, null, MESSAGE, DATE);

        assertEquals(first.head(), again.head());
        assertEquals(first.head(), remote("refs/heads/asf/one"));
        // Nothing but the branch of the work item changed.
        assertEquals(base, remote("refs/heads/main"));
    }

    @Test
    void aConflictRoundAlsoMergesTheBaseBranchIntoTheBranch() throws Exception {
        git(work, "checkout", "--quiet", "main");
        write("A.txt", "1\ntwo\n3\n");
        git(work, "add", "--all");
        commit("moved");
        var moved = rev("HEAD");
        git(work, "push", "--quiet", bare.toString(), "main");
        // The agent resolved the conflict in a sandbox that was based on the moved base.
        var round = patch(moved, () -> {
            write("A.txt", "1\nresolved\n3\n");
            write("B.txt", "b\nfirst\n");
        });

        var update = workspace.update(TOKEN, "acme/demo", "asf/one", moved, round, head, moved, MESSAGE, DATE);

        var parents = git(bare, "log", "-1", "--format=%P", update.head()).strip().split(" ");
        assertEquals(List.of(head, moved), List.of(parents));
        assertEquals("1\nresolved\n3\n", git(bare, "show", update.head() + ":A.txt"));
        // The pull request merges again: the base branch is an ancestor of the branch.
        git(bare, "merge-base", "--is-ancestor", moved, update.head());
    }

    @Test
    void aPersonsCommitPushedDuringTheRoundIsMergedWhenItMergesCleanly() throws Exception {
        var round = patch(base, () -> write("B.txt", "b\nfirst\nsecond\n"));
        var person = personPushes(head, "C.txt", "by a person\n");

        var update = workspace.update(TOKEN, "acme/demo", "asf/one", base, round, head, null, MESSAGE, DATE);

        assertEquals(2, update.made().size());
        assertEquals(update.head(), remote("refs/heads/asf/one"));
        git(bare, "merge-base", "--is-ancestor", person, update.head());
        assertEquals("by a person\n", git(bare, "show", update.head() + ":C.txt"));
        assertEquals("b\nfirst\nsecond\n", git(bare, "show", update.head() + ":B.txt"));
        assertEquals("asf[bot]", git(bare, "log", "-1", "--format=%cn", update.head()).strip());
    }

    @Test
    void aPersonsCommitThatConflictsWithTheRoundLeavesTheBranchAsItIs() throws Exception {
        var round = patch(base, () -> write("B.txt", "b\nfirst\nsecond\n"));
        var person = personPushes(head, "B.txt", "b\nfirst\nby a person\n");

        var refused = assertThrows(
                DeliveryRefused.class,
                () -> workspace.update(TOKEN, "acme/demo", "asf/one", base, round, head, null, MESSAGE, DATE));

        assertTrue(refused.getMessage().contains("B.txt"), refused.getMessage());
        assertEquals(person, remote("refs/heads/asf/one"));
    }

    @Test
    void conflictMarkersAreNotPushed() throws Exception {
        var round = patch(base, () -> write("A.txt", "1\n<<<<<<< HEAD\ntwo\n=======\nII\n>>>>>>> branch\n3\n"));

        var refused = assertThrows(
                DeliveryRefused.class,
                () -> workspace.update(TOKEN, "acme/demo", "asf/one", base, round, head, null, MESSAGE, DATE));

        assertTrue(refused.getMessage().contains("A.txt"), refused.getMessage());
        assertEquals(head, remote("refs/heads/asf/one"));
    }

    @Test
    void aRoundThatChangesNothingPushesNothing() throws Exception {
        var imported = workspace.importBranch(TOKEN, "acme/demo", head, base, base, false);

        var update = workspace.update(TOKEN, "acme/demo", "asf/one", base, imported.patch(), head, null, MESSAGE, DATE);

        assertEquals(head, update.head());
        assertTrue(update.made().isEmpty());
        assertEquals(head, remote("refs/heads/asf/one"));
    }

    @Test
    void aPushThatTheBranchMovedUnderIsTransientAndNeverForced() throws Exception {
        var round = patch(base, () -> write("B.txt", "b\nfirst\nsecond\n"));
        var hook = bare.resolve("hooks/pre-receive");
        Files.createDirectories(hook.getParent());
        Files.writeString(hook, "#!/bin/sh\necho '! [remote rejected] (non-fast-forward)' >&2\nexit 1\n");
        hook.toFile().setExecutable(true);

        var failure = assertThrows(
                RuntimeException.class,
                () -> workspace.update(TOKEN, "acme/demo", "asf/one", base, round, head, null, MESSAGE, DATE));

        assertInstanceOf(TransientDeliveryException.class, failure);
        assertEquals(head, remote("refs/heads/asf/one"));
    }

    @Test
    void aPatchThatDoesNotApplyIsRefused() {
        var patch = """
                diff --git a/B.txt b/B.txt
                --- a/B.txt
                +++ b/B.txt
                @@ -1 +1 @@
                -something else
                +x
                """;

        var refused = assertThrows(
                DeliveryRefused.class,
                () -> workspace.update(TOKEN, "acme/demo", "asf/one", base, Patch.of(patch.getBytes()), head, null, MESSAGE, DATE));

        assertTrue(refused.getMessage().contains("does not apply"));
        assertFalse(refused.getMessage().contains("ghs_secretToken123"));
    }

    @Test
    void theUnknownCommitOfARoundIsRefusedWithoutTheToken() {
        var failure = assertThrows(
                DeliveryRefused.class,
                () -> workspace.importBranch(TOKEN, "acme/demo", "0".repeat(40), base, base, false));

        assertFalse(String.valueOf(failure.getMessage()).contains("ghs_secretToken123"));
    }

    @Test
    void theChangeOfAPullRequestIsTakenAgainstTheCommitWhereItParted() throws Exception {
        // The base branch moves on after the branch of the pull request was made.
        git(work, "checkout", "--quiet", "--detach", base);
        write("C.txt", "later\n");
        git(work, "add", "--all");
        commit("main moves");
        var moved = rev("HEAD");
        git(work, "push", "--quiet", bare.toString(), "HEAD:refs/heads/main");

        var imported = workspace.importBranch(TOKEN, "acme/demo", head, moved, base, false);

        var patch = new String(imported.patch().bytes(), StandardCharsets.UTF_8);
        assertEquals(base, imported.baseCommit());
        assertTrue(patch.contains("+first"), patch);
        assertFalse(patch.contains("C.txt"), patch);
    }

    @Test
    void aChangeOverTheLimitIsRefusedWithTheLimit() throws Exception {
        var small = new GitWorkspace("file://" + root.resolve("remote"), 10);

        var refused = assertThrows(
                DeliveryRefused.class, () -> small.importBranch(TOKEN, "acme/demo", head, base, base, false));

        assertTrue(refused.getMessage().contains("10 bytes"), refused.getMessage());
    }
}
