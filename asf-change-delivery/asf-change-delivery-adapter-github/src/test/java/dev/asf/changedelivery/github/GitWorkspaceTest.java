package dev.asf.changedelivery.github;

import dev.asf.platform.kernel.Patch;
import dev.asf.changedelivery.core.DeliveryRefused;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Against bare repositories on disk, with patches made as the sandbox makes them. */
class GitWorkspaceTest {

    private static final Instant DATE = Instant.parse("2026-01-02T03:04:05Z");
    private static final GitHubCredential TOKEN = new GitHubCredential("ghs_secretToken123", null);

    @TempDir
    Path root;

    private Path bare;
    private Path work;
    private String base;
    private GitWorkspace workspace;

    @BeforeEach
    void repository() throws Exception {
        bare = root.resolve("remote/acme/demo.git");
        work = root.resolve("work");
        Files.createDirectories(bare);
        Files.createDirectories(work);
        git(bare, "init", "--bare", "--quiet", "-b", "main");
        git(work, "init", "--quiet", "-b", "main");
        write("README.md", "hello\n");
        write("old.txt", "to delete\n");
        write("run.sh", "#!/bin/sh\n");
        write("with space/é.txt", "accent\n");
        Files.createSymbolicLink(work.resolve("link"), Path.of("README.md"));
        git(work, "add", "--all");
        git(work, "-c", "user.name=t", "-c", "user.email=t@t", "commit", "--quiet", "-m", "base");
        base = git(work, "rev-parse", "HEAD").strip();
        git(work, "push", "--quiet", bare.toString(), "main");
        // The branch that must stay as it is.
        git(work, "push", "--quiet", bare.toString(), "HEAD:refs/heads/other");
        workspace = new GitWorkspace("file://" + root.resolve("remote"));
    }

    private void write(String file, String content) throws IOException {
        var path = work.resolve(file);
        Files.createDirectories(path.getParent());
        Files.writeString(path, content);
    }

    @Test
    void aMissingOrBrokenGitIsFoundBeforeItIsNeeded() {
        workspace.requireGit();

        for (var program : List.of(root.resolve("no-git").toString(), "false")) {
            var without = new GitWorkspace(program, "file:///", "a", "a@example.org", Duration.ofMinutes(1), 1);
            assertThrows(IllegalStateException.class, without::requireGit, program);
        }
    }

    private static String git(Path directory, String... arguments) throws Exception {
        var command = new ArrayList<String>();
        command.add("git");
        command.addAll(List.of(arguments));
        var process = new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true).start();
        var output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor(), String.join(" ", command) + ": " + output);
        return output;
    }

    /** What the sandbox collects: everything staged, against the base commit. */
    private Patch patch() throws Exception {
        git(work, "add", "--all");
        return Patch.of(gitBytes(
                work, "diff", "--cached", "--binary", "--no-color", "--no-ext-diff", "--no-textconv", "--no-renames",
                "--src-prefix=a/", "--dst-prefix=b/", base));
    }

    private static byte[] gitBytes(Path directory, String... arguments) throws Exception {
        var command = new ArrayList<String>();
        command.add("git");
        command.addAll(List.of(arguments));
        var process = new ProcessBuilder(command).directory(directory.toFile()).start();
        var output = process.getInputStream().readAllBytes();
        assertEquals(0, process.waitFor(), String.join(" ", command));
        return output;
    }

    private static Patch of(String patch) {
        return Patch.of(patch.getBytes(StandardCharsets.UTF_8));
    }

    private String push(Patch patch, String branch) {
        return workspace.push(TOKEN, "acme/demo", base, patch, branch, "Add things\n\nASF-Work-Item: 1\n", DATE);
    }

    private String show(String ref, String path) throws Exception {
        return git(bare, "show", ref + ":" + path);
    }

    @Test
    void deliversAddedChangedDeletedBinaryEmptyAndLinkedFiles() throws Exception {
        write("added.txt", "new\n");
        write("README.md", "changed\n");
        Files.delete(work.resolve("old.txt"));
        Files.write(work.resolve("image.bin"), new byte[] {0, 1, 2, (byte) 0xff, 0, 7});
        write("empty.txt", "");
        write("with space/ñandú ü.txt", "unicode\n");
        Files.setPosixFilePermissions(work.resolve("run.sh"), PosixFilePermissions.fromString("rwxr-xr-x"));
        Files.createSymbolicLink(work.resolve("link2"), Path.of("added.txt"));
        var patch = patch();

        var commit = push(patch, "asf/one");

        assertEquals(commit, git(bare, "rev-parse", "refs/heads/asf/one").strip());
        assertEquals(base, git(bare, "rev-parse", "asf/one^").strip());
        assertEquals("new\n", show("asf/one", "added.txt"));
        assertEquals("changed\n", show("asf/one", "README.md"));
        assertEquals("", show("asf/one", "empty.txt"));
        assertEquals("unicode\n", show("asf/one", "with space/ñandú ü.txt"));
        assertFalse(git(bare, "ls-tree", "-r", "--name-only", "asf/one").contains("old.txt"));
        assertTrue(git(bare, "ls-tree", "asf/one", "run.sh").startsWith("100755"));
        assertTrue(git(bare, "ls-tree", "asf/one", "link2").startsWith("120000"));
        // Exactly the change: the tree is the one that the agent had.
        git(work, "add", "--all");
        assertEquals(git(work, "write-tree").strip(), git(bare, "rev-parse", "asf/one^{tree}").strip());
        assertEquals("Add things\n\nASF-Work-Item: 1\n", git(bare, "log", "-1", "--format=%B", "asf/one").stripTrailing() + "\n");
        assertEquals("asf[bot]", git(bare, "log", "-1", "--format=%an", "asf/one").strip());
        assertEquals("asf[bot]", git(bare, "log", "-1", "--format=%cn", "asf/one").strip());
    }

    @Test
    void pushesAFileThatIsNotUtf8WithTheSameBytes() throws Exception {
        var content = "caf\u00e9\n\u00c5\n".getBytes(StandardCharsets.ISO_8859_1);
        Files.write(work.resolve("latin.txt"), content);

        push(patch(), "asf/one");

        assertArrayEquals(content, gitBytes(bare, "show", "asf/one:latin.txt"));
    }

    @Test
    void twoRunsGiveTheSameCommitAndOnlyItsBranchChanges() throws Exception {
        write("added.txt", "new\n");
        var patch = patch();
        var mainBefore = git(bare, "rev-parse", "main").strip();
        var otherBefore = git(bare, "rev-parse", "other").strip();

        var first = push(patch, "asf/one");
        var second = push(patch, "asf/one");

        assertEquals(first, second);
        assertEquals(mainBefore, git(bare, "rev-parse", "main").strip());
        assertEquals(otherBefore, git(bare, "rev-parse", "other").strip());
        var refs = git(bare, "for-each-ref", "--format=%(refname)").lines().sorted().toList();
        assertEquals(List.of("refs/heads/asf/one", "refs/heads/main", "refs/heads/other"), refs);
    }

    @Test
    void aBranchThatSomeoneMovedIsSetBack() throws Exception {
        write("added.txt", "new\n");
        var patch = patch();
        var commit = push(patch, "asf/one");
        git(bare, "update-ref", "refs/heads/asf/one", base);

        assertEquals(commit, push(patch, "asf/one"));
        assertEquals(commit, git(bare, "rev-parse", "asf/one").strip());
    }

    @Test
    void aPatchThatDoesNotApplyIsRefused() {
        var patch = """
                diff --git a/README.md b/README.md
                --- a/README.md
                +++ b/README.md
                @@ -1 +1 @@
                -something else
                +x
                """;

        var refused = assertThrows(DeliveryRefused.class, () -> push(of(patch), "asf/one"));

        assertTrue(refused.getMessage().contains("does not apply"));
        assertFalse(refused.getMessage().contains(TOKEN.toString().replace("[redacted]", "x")) );
    }

    @Test
    void aMissingBaseCommitIsRefused() throws Exception {
        write("added.txt", "new\n");
        var patch = patch();

        var refused = assertThrows(
                DeliveryRefused.class,
                () -> workspace.push(TOKEN, "acme/demo", "0".repeat(40), patch, "asf/one", "m\n", DATE));

        assertTrue(refused.getMessage().contains("base commit"), refused.getMessage());
        assertEquals(0, git(bare, "for-each-ref", "refs/heads/asf").length());
    }

    @Test
    void anUnknownRepositoryIsNotRefusedAsAMissingCommitButFailsWithoutTheToken() {
        var other = new GitWorkspace("file://" + root.resolve("nowhere"));

        var failure = assertThrows(RuntimeException.class, () -> other.push(TOKEN, "acme/demo", base, of(""), "asf/x", "m", DATE));

        assertFalse(String.valueOf(failure.getMessage()).contains("ghs_secretToken123"));
    }

    @Test
    void theTokenReachesGitThroughTheEnvironmentOnly() throws Exception {
        var log = root.resolve("calls.log");
        var wrapper = root.resolve("git-wrapper");
        Files.writeString(wrapper, """
                #!/bin/sh
                {
                  echo "ARGS: $*"
                  echo "CONFIG: $(cat .git/config 2>/dev/null)"
                  echo "ENV: $GIT_CONFIG_VALUE_0"
                  echo "PWD: $(pwd)"
                } >> '%s'
                exec git "$@"
                """.formatted(log));
        Files.setPosixFilePermissions(wrapper, PosixFilePermissions.fromString("rwxr-xr-x"));
        var wrapped = new GitWorkspace(
                wrapper.toString(), "file://" + root.resolve("remote"), "asf[bot]", "bot@example.org",
                Duration.ofMinutes(1), GitWorkspace.DEFAULT_MAX_CHANGE_BYTES);
        write("added.txt", "new\n");

        wrapped.push(TOKEN, "acme/demo", base, patch(), "asf/one", "m\n", DATE);

        var text = Files.readString(log);
        var basic = java.util.Base64.getEncoder().encodeToString("x-access-token:ghs_secretToken123".getBytes(StandardCharsets.UTF_8));
        assertTrue(text.contains("ENV: Authorization: Basic " + basic), "Git gets it in the environment");
        assertFalse(text.replace("ENV: Authorization: Basic " + basic, "").contains(basic));
        assertFalse(text.contains("ghs_secretToken123"));
        // Neither the arguments nor the configuration of the workspace hold it.
        for (var line : text.lines().filter(l -> l.startsWith("ARGS:") || l.startsWith("CONFIG:")).toList()) {
            assertFalse(line.contains("ghs_secret") || line.contains(basic), line);
        }
    }

    @Test
    void theWorkspaceIsDeletedAfterwardsAlsoAfterAFailure() throws Exception {
        var directories = Path.of(System.getProperty("java.io.tmpdir"));
        var before = leftovers(directories);

        write("added.txt", "new\n");
        push(patch(), "asf/ok");
        assertThrows(DeliveryRefused.class, () -> push(of("diff --git a/x b/x\n--- a/x\n+++ b/x\n@@ -1 +1 @@\n-a\n+b\n"), "asf/bad"));

        assertEquals(before, leftovers(directories));
    }

    private static List<String> leftovers(Path directory) throws IOException {
        try (Stream<Path> entries = Files.list(directory)) {
            return entries.map(p -> p.getFileName().toString()).filter(n -> n.startsWith("asf-delivery-")).sorted().toList();
        }
    }
}
