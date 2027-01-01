package dev.asf.changedelivery.github;

import dev.asf.platform.github.Redaction;
import java.io.OutputStream;
import dev.asf.platform.kernel.Patch;
import dev.asf.changedelivery.core.DeliveryRefused;
import dev.asf.changedelivery.core.domain.port.Credential;
import dev.asf.changedelivery.core.domain.port.Workspace;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Builds the commit on the host in a new directory, which is always deleted, and pushes it. The credential
 * reaches Git through its environment only: not in an argument, a URL or a file.
 */
public class GitWorkspace implements Workspace {

    private static final Pattern BASE_MISSING = Pattern.compile(
            "(?i)not our ref|couldn't find remote ref|unadvertised object|bad object|reference is not a tree"
                    + "|not a valid object|invalid revision|fatal: remote error: upload-pack");
    /** The largest change that is imported from a branch, unless configured otherwise. */
    public static final int DEFAULT_MAX_CHANGE_BYTES = 20 * 1024 * 1024;

    private static final Pattern NOT_FAST_FORWARD = Pattern.compile(
            "(?i)non-fast-forward|fetch first|stale info|\\(fast-forward\\)|updates were rejected");
    private static final Pattern ACCESS = Pattern.compile(
            "(?i)authentication failed|repository not found|returned error: (401|403|404)|permission to .* denied"
                    + "|could not read username|invalid credentials");
    private static final Pattern REFUSED_PUSH = Pattern.compile(
            "(?i)protected branch|GH0\\d\\d|declined|signed commits|rule violations|cannot lock ref|"
                    + "hook declined|refusing to|returned error: 422|permission");

    private final String git;
    private final String githubUrl;
    private final String authorName;
    private final String authorEmail;
    private final Duration timeout;
    private final int maxChangeBytes;

    /**
     * @param git the Git program
     * @param githubUrl the address of the platform, for example {@code https://github.com}; repositories are
     *     {@code <githubUrl>/<owner>/<name>.git}
     * @param authorName who the commit comes from, for both author and committer
     * @param maxChangeBytes the largest change that is imported from a branch
     */
    public GitWorkspace(
            String git,
            String githubUrl,
            String authorName,
            String authorEmail,
            Duration timeout,
            int maxChangeBytes) {
        this.maxChangeBytes = maxChangeBytes;
        this.git = git;
        this.githubUrl = githubUrl.replaceAll("/+$", "");
        this.authorName = authorName;
        this.authorEmail = authorEmail;
        this.timeout = timeout;
    }

    public GitWorkspace(String githubUrl) {
        this(githubUrl, DEFAULT_MAX_CHANGE_BYTES);
    }

    public GitWorkspace(String githubUrl, int maxChangeBytes) {
        this("git", githubUrl, "asf[bot]", "asf[bot]@users.noreply.github.com", Duration.ofMinutes(5), maxChangeBytes);
    }

    /**
     * Throws unless Git runs here. A push without it would look like a failure that passes, and be repeated for a
     * long time, so the process asks when it starts.
     */
    public void requireGit() {
        var directory = newDirectory();
        try {
            requireOk(new Run(directory, "", Instant.EPOCH).git(null, "--version"), "tell its version", "");
        } finally {
            delete(directory);
        }
    }

    @Override
    public String push(
            Credential credential,
            String repository,
            String baseCommit,
            Patch patch,
            String branch,
            String message,
            Instant date) {
        var token = ((GitHubCredential) credential).token();
        var url = githubUrl + "/" + repository + ".git";
        var directory = newDirectory();
        try {
            var run = new Run(directory, token, date);
            run.git(null, "init", "--quiet", "--template=");
            var fetch = run.git(null, "fetch", "--quiet", "--depth=1", url, baseCommit);
            if (fetch.exit != 0) {
                throw fetchFailure(fetch, repository, baseCommit, token);
            }
            requireOk(run.git(null, "checkout", "--quiet", "--detach", "FETCH_HEAD"), "check out " + baseCommit, token);
            var apply = run.git(patch.bytes(), "apply", "--index", "--binary", "-");
            if (apply.exit != 0) {
                throw new DeliveryRefused("The change does not apply to the commit " + baseCommit + " of "
                        + repository + ": " + Redaction.summary(apply.stderr, token, 2));
            }
            requireOk(
                    run.git(message.getBytes(StandardCharsets.UTF_8), "commit", "--quiet", "--no-verify",
                            "--allow-empty-message", "-F", "-"),
                    "commit", token);
            var head = requireOk(run.git(null, "rev-parse", "HEAD"), "read the commit", token).stdout().strip();
            // Forced, but only to the branch of this work item: nothing else in the refspec depends on input.
            var push = run.git(null, "push", "--quiet", "--force", url, "HEAD:refs/heads/" + branch);
            if (push.exit != 0) {
                throw pushFailure(push, repository, branch, token);
            }
            return head;
        } finally {
            delete(directory);
        }
    }

    @Override
    public ImportedChange importBranch(
            Credential credential, String repository, String head, String base, String mergeBase, boolean conflict) {
        var token = ((GitHubCredential) credential).token();
        var url = githubUrl + "/" + repository + ".git";
        var directory = newDirectory();
        try {
            var run = new Run(directory, token, Instant.EPOCH);
            run.git(null, "init", "--quiet", "--template=");
            fetch(run, url, repository, head, token);
            fetch(run, url, repository, mergeBase, token);
            var diff = requireOk(
                    run.git(maxChangeBytes, null, "diff", "--binary", "--no-color", "--no-ext-diff", "--no-textconv",
                            "--no-renames", "--src-prefix=a/", "--dst-prefix=b/", mergeBase, head),
                    "read the changes of the branch", token);
            if (diff.truncated) {
                throw new DeliveryRefused("The branch of the pull request differs from its base by more than "
                        + size(maxChangeBytes) + ".");
            }
            var patch = Patch.of(diff.out);
            if (!conflict) {
                return new ImportedChange(mergeBase, patch, false, List.of());
            }
            fetch(run, url, repository, base, token);
            return new ImportedChange(base, patch, true, conflictingFiles(run, base, mergeBase, head, patch, token));
        } finally {
            delete(directory);
        }
    }

    private static String size(int bytes) {
        var megabyte = 1024 * 1024;
        return bytes % megabyte == 0 ? bytes / megabyte + " MB" : bytes + " bytes";
    }

    /** The files that the sandbox will find in conflict: those that applying the change with a three-way merge leaves. */
    private static List<String> conflictingFiles(
            Run run, String base, String mergeBase, String head, Patch patch, String token) {
        requireOk(run.git(null, "checkout", "--quiet", "--detach", base), "check out " + base, token);
        var apply = run.git(patch.bytes(), "apply", "--3way", "--index", "--binary", "-");
        var files = new java.util.TreeSet<String>();
        run.git(null, "diff", "--name-only", "--diff-filter=U").stdout().lines().forEach(files::add);
        if (files.isEmpty()) {
            Pattern.compile("(?m)^error: (?:patch failed: (.+):\\d+|(.+): already exists in working directory)$")
                    .matcher(apply.stderr).results()
                    .forEach(match -> files.add(match.group(1) != null ? match.group(1) : match.group(2)));
        }
        if (files.isEmpty()) {
            // The files that the branch and the base branch both changed since they parted.
            var theirs = run.git(null, "diff", "--name-only", mergeBase, base).stdout().lines().toList();
            run.git(null, "diff", "--name-only", mergeBase, head).stdout().lines()
                    .filter(theirs::contains)
                    .forEach(files::add);
        }
        return List.copyOf(files);
    }

    @Override
    public Update update(
            Credential credential,
            String repository,
            String branch,
            String baseCommit,
            Patch patch,
            String importedHead,
            String extraParent,
            String message,
            Instant date) {
        var token = ((GitHubCredential) credential).token();
        var url = githubUrl + "/" + repository + ".git";
        var directory = newDirectory();
        try {
            var run = new Run(directory, token, date);
            run.git(null, "init", "--quiet", "--template=");
            fetch(run, url, repository, baseCommit, token);
            fetch(run, url, repository, importedHead, token);
            if (extraParent != null && !extraParent.equals(baseCommit)) {
                fetch(run, url, repository, extraParent, token);
            }
            requireOk(run.git(null, "checkout", "--quiet", "--detach", baseCommit), "check out " + baseCommit, token);
            var apply = run.git(patch.bytes(), "apply", "--index", "--binary", "-");
            if (apply.exit != 0) {
                throw new DeliveryRefused("The change does not apply to the commit " + baseCommit + " of "
                        + repository + ": " + Redaction.summary(apply.stderr, token, 2));
            }
            var markers = conflictMarkers(run);
            if (!markers.isEmpty()) {
                throw new DeliveryRefused("The change still contains conflict markers in: " + String.join(", ", markers)
                        + ". Nothing was pushed.");
            }
            var tree = requireOk(run.git(null, "write-tree"), "write the tree", token).stdout().strip();
            var headTree = requireOk(run.git(null, "rev-parse", importedHead + "^{tree}"), "read the head", token)
                    .stdout().strip();
            String commit;
            if (tree.equals(headTree) && extraParent == null) {
                // The round changed nothing in the branch.
                commit = importedHead;
            } else {
                var parents = new ArrayList<String>(List.of("-p", importedHead));
                if (extraParent != null) {
                    parents.addAll(List.of("-p", extraParent));
                }
                var arguments = new ArrayList<String>(List.of("commit-tree", tree));
                arguments.addAll(parents);
                arguments.addAll(List.of("-F", "-"));
                commit = requireOk(
                                run.git(message.getBytes(StandardCharsets.UTF_8), arguments.toArray(String[]::new)),
                                "commit", token)
                        .stdout().strip();
            }
            var made = new ArrayList<String>();
            if (!commit.equals(importedHead)) {
                made.add(commit);
            }
            var remote = remoteHead(run, url, repository, branch, token);
            if (commit.equals(remote)) {
                // Pushed before a crash.
                return new Update(commit, made);
            }
            if (remote == null || remote.equals(importedHead)) {
                if (commit.equals(importedHead)) {
                    return new Update(commit, made);
                }
                push(run, url, repository, branch, commit, token);
                return new Update(commit, made);
            }
            // People pushed while the round ran: both stay, if they merge.
            var merged = mergeWithRemote(run, url, repository, remote, commit, message, token);
            made.add(merged);
            push(run, url, repository, branch, merged, token);
            return new Update(merged, made, true);
        } finally {
            delete(directory);
        }
    }

    @Override
    public RedoneMerge redoMerge(
            Credential credential,
            String repository,
            String branchParent,
            String baseParent,
            String mergeBase,
            String merge) {
        var token = ((GitHubCredential) credential).token();
        var url = githubUrl + "/" + repository + ".git";
        var directory = newDirectory();
        try {
            var run = new Run(directory, token, Instant.EPOCH);
            run.git(null, "init", "--quiet", "--template=");
            // Long markers, which no file has by itself. This file counts before those of the repository.
            Files.createDirectories(directory.resolve(".git/info"));
            Files.writeString(
                    directory.resolve(".git/info/attributes"), "* conflict-marker-size=" + MergedFile.MARKER + "\n");
            for (var commit : List.of(mergeBase, branchParent, baseParent, merge)) {
                fetch(run, url, repository, commit, token);
            }
            var redone = run.git(
                    null, "-c", "merge.conflictStyle=diff3", "merge-tree", "--write-tree", "-z", "--no-messages",
                    "--merge-base=" + mergeBase, branchParent, baseParent);
            // 1 says that there are conflicts.
            if (redone.exit != 0 && redone.exit != 1) {
                requireOk(redone, "merge " + baseParent + " into " + branchParent + " again", token);
            }
            var output = redone.latin1().split("\0");
            var tree = output[0];
            // The files in conflict, each with its entry in the branch, null if the branch does not have it.
            var conflicts = new TreeMap<String, String>();
            for (var line : List.of(output).subList(1, output.length)) {
                var tab = line.indexOf('\t');
                var entry = line.substring(0, tab).split(" ");
                conflicts.merge(
                        line.substring(tab + 1),
                        entry[2].equals("2") ? entry[0] + " " + entry[1] : "",
                        (one, other) -> one.isEmpty() ? other : one);
            }
            var made = entries(run, tree, token);
            var committed = entries(run, merge, token);
            var resolved = new ArrayList<ResolvedFile>();
            for (var conflict : conflicts.entrySet()) {
                var path = conflict.getKey();
                var ofGit = made.remove(path);
                var ofPerson = committed.remove(path);
                var parts = ofGit == null ? null : MergedFile.parts(content(run, ofGit, token));
                if (parts == null) {
                    // Without conflicts between lines: it conflicts as a whole.
                    if (!conflict.getValue().equals(ofPerson == null ? "" : ofPerson)) {
                        return new RedoneMerge(false, List.of());
                    }
                } else if (ofPerson == null || !mode(ofPerson).equals(mode(ofGit))) {
                    return new RedoneMerge(false, List.of());
                } else {
                    resolved.add(new ResolvedFile(path, parts, MergedFile.lines(content(run, ofPerson, token))));
                }
            }
            return new RedoneMerge(made.equals(committed), resolved);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            delete(directory);
        }
    }

    /** The files of a tree or commit: their mode and object by their path. Paths are Latin-1, which loses no byte. */
    private static Map<String, String> entries(Run run, String tree, String token) {
        var entries = new HashMap<String, String>();
        for (var line : requireOk(run.git(null, "ls-tree", "-r", "-z", tree), "list the files of " + tree, token)
                .latin1().split("\0")) {
            if (!line.isEmpty()) {
                var tab = line.indexOf('\t');
                var entry = line.substring(0, tab).split(" ");
                entries.put(line.substring(tab + 1), entry[0] + " " + entry[2]);
            }
        }
        return entries;
    }

    private static String mode(String entry) {
        return entry.substring(0, entry.indexOf(' '));
    }

    /** The content of a file, as Latin-1. Empty for a submodule, which has none here. */
    private String content(Run run, String entry, String token) {
        if (mode(entry).equals("160000")) {
            return "";
        }
        var blob = requireOk(
                run.git(maxChangeBytes, null, "cat-file", "blob", entry.substring(entry.indexOf(' ') + 1)),
                "read a file", token);
        if (blob.truncated) {
            throw new DeliveryRefused("A file in conflict is larger than " + size(maxChangeBytes) + ".");
        }
        return blob.latin1();
    }

    private String mergeWithRemote(
            Run run, String url, String repository, String remote, String commit, String message, String token) {
        var deepen = run.git(null, "fetch", "--quiet", "--depth=200", url, remote);
        if (deepen.exit != 0) {
            throw fetchFailure(deepen, repository, remote, token);
        }
        // The index still holds the change of the round, which is already a commit.
        requireOk(run.git(null, "checkout", "--quiet", "--force", "--detach", remote), "check out the branch", token);
        var merge = run.git(
                null,
                "merge", "--no-ff", "--no-edit", "--quiet",
                "-m", "Merge the changes that were pushed during the round\n\n" + trailers(message),
                commit);
        if (merge.exit != 0) {
            var files = new java.util.TreeSet<String>();
            run.git(null, "diff", "--name-only", "--diff-filter=U").stdout().lines().forEach(files::add);
            run.git(null, "merge", "--abort");
            throw new DeliveryRefused("People pushed to the branch while it was revised, and their changes "
                    + (files.isEmpty()
                            ? "cannot be merged with the new commit: " + Redaction.summary(merge.stderr, token, 2)
                            : "conflict with the new commit in: " + String.join(", ", files))
                    + ". Nothing was pushed; their commits remain. Resolve it on the branch and retry.");
        }
        return requireOk(run.git(null, "rev-parse", "HEAD"), "read the merge", token).stdout().strip();
    }

    /** The lines of the message that name the work item and the run. */
    private static String trailers(String message) {
        return message.lines().filter(line -> line.startsWith("ASF-")).collect(java.util.stream.Collectors.joining("\n")) + "\n";
    }

    private static List<String> conflictMarkers(Run run) {
        var check = run.git(null, "diff", "--cached", "--check");
        var files = new java.util.TreeSet<String>();
        check.stdout().lines()
                .filter(line -> line.contains("leftover conflict marker"))
                .map(line -> line.substring(0, Math.max(0, line.indexOf(':'))))
                .filter(file -> !file.isEmpty())
                .forEach(files::add);
        return List.copyOf(files);
    }

    private static String remoteHead(Run run, String url, String repository, String branch, String token) {
        var result = run.git(null, "ls-remote", url, "refs/heads/" + branch);
        if (result.exit != 0) {
            throw fetchFailure(result, repository, branch, token);
        }
        var line = result.stdout().lines().findFirst().orElse(null);
        return line == null || line.isBlank() ? null : line.split("\\s+")[0];
    }

    /** Never forced: a branch that moved makes the platform refuse, and the caller starts again from the branch. */
    private static void push(Run run, String url, String repository, String branch, String commit, String token) {
        var push = run.git(null, "push", "--quiet", url, commit + ":refs/heads/" + branch);
        if (push.exit != 0) {
            if (NOT_FAST_FORWARD.matcher(push.stderr).find()) {
                throw new TransientDeliveryException(
                        "The branch " + branch + " of " + repository + " moved while it was updated.");
            }
            throw pushFailure(push, repository, branch, token);
        }
    }

    private static void fetch(Run run, String url, String repository, String commit, String token) {
        var fetch = run.git(null, "fetch", "--quiet", "--depth=1", url, commit);
        if (fetch.exit != 0) {
            throw fetchFailure(fetch, repository, commit, token);
        }
    }

    private static Path newDirectory() {
        try {
            return Files.createTempDirectory("asf-delivery-");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Result requireOk(Result result, String what, String token) {
        if (result.exit != 0) {
            throw new IllegalStateException("Git could not " + what + ": " + Redaction.summary(result.stderr, token, 2));
        }
        return result;
    }

    private static RuntimeException fetchFailure(Result fetch, String repository, String base, String token) {
        var text = fetch.stderr;
        if (ACCESS.matcher(text).find()) {
            return new DeliveryRefused("The GitHub App has no access to " + repository
                    + ": " + Redaction.summary(text, token, 2));
        }
        if (BASE_MISSING.matcher(text).find()) {
            return new DeliveryRefused("The base commit " + base + " does not exist in " + repository
                    + " on the platform, so the change cannot be delivered on it.");
        }
        return new TransientDeliveryException("Git could not fetch " + repository + ": "
                + Redaction.summary(text, token, 2));
    }

    private static RuntimeException pushFailure(Result push, String repository, String branch, String token) {
        var text = push.stderr;
        if (ACCESS.matcher(text).find()) {
            return new DeliveryRefused("The GitHub App may not push to " + repository
                    + ": " + Redaction.summary(text, token, 2));
        }
        if (REFUSED_PUSH.matcher(text).find()) {
            return new DeliveryRefused("The platform refused the push of " + branch + " to " + repository
                    + ": " + Redaction.summary(text, token, 3));
        }
        return new TransientDeliveryException("Git could not push " + branch + " to " + repository + ": "
                + Redaction.summary(text, token, 2));
    }

    /** {@code out} is the output byte for byte; {@code truncated} says that it is not all of it. */
    private record Result(int exit, byte[] out, boolean truncated, String stderr) {

        String stdout() {
            return new String(out, StandardCharsets.UTF_8);
        }

        /** For content and paths in any encoding: every byte is one character. */
        String latin1() {
            return new String(out, StandardCharsets.ISO_8859_1);
        }
    }

    /** One Git command after the other in the directory, with the environment that all of them share. */
    private final class Run {

        private final Path directory;
        private final String token;
        private final Instant date;

        Run(Path directory, String token, Instant date) {
            this.directory = directory;
            this.token = token;
            this.date = date;
        }

        Result git(byte[] stdin, String... arguments) {
            return git(Integer.MAX_VALUE, stdin, arguments);
        }

        /** Keeps at most {@code maxOutputBytes} of the output. */
        Result git(int maxOutputBytes, byte[] stdin, String... arguments) {
            var command = new ArrayList<String>();
            command.add(git);
            command.addAll(List.of(arguments));
            var builder = new ProcessBuilder(command).directory(directory.toFile());
            var env = builder.environment();
            env.clear();
            env.putAll(environment());
            Process process;
            try {
                process = builder.start();
            } catch (IOException e) {
                throw new IllegalStateException("Git cannot be started", e);
            }
            try {
                var out = reader(process.getInputStream(), maxOutputBytes);
                var err = reader(process.getErrorStream(), Integer.MAX_VALUE);
                try (var in = process.getOutputStream()) {
                    if (stdin != null) {
                        in.write(stdin);
                    }
                } catch (IOException _) {
                    // Git ended without reading it; the exit code says why.
                }
                if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                    process.destroyForcibly();
                    throw new TransientDeliveryException("Git did not finish within " + timeout);
                }
                var output = out.get();
                return new Result(
                        process.exitValue(),
                        output.bytes(),
                        output.truncated(),
                        new String(err.get().bytes(), StandardCharsets.UTF_8));
            } catch (InterruptedException e) {
                process.destroyForcibly();
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while Git ran", e);
            }
        }

        private Map<String, String> environment() {
            var basic = Base64.getEncoder().encodeToString(("x-access-token:" + token).getBytes(StandardCharsets.UTF_8));
            var iso = date.toString();
            return Map.ofEntries(
                    Map.entry("PATH", System.getenv().getOrDefault("PATH", "/usr/bin:/bin")),
                    Map.entry("HOME", directory.toString()),
                    Map.entry("LC_ALL", "C"),
                    Map.entry("GIT_CONFIG_NOSYSTEM", "1"),
                    Map.entry("GIT_CONFIG_GLOBAL", "/dev/null"),
                    Map.entry("GIT_TERMINAL_PROMPT", "0"),
                    Map.entry("GIT_CONFIG_COUNT", "3"),
                    Map.entry("GIT_CONFIG_KEY_0", "http.extraHeader"),
                    Map.entry("GIT_CONFIG_VALUE_0", "Authorization: Basic " + basic),
                    Map.entry("GIT_CONFIG_KEY_1", "credential.helper"),
                    Map.entry("GIT_CONFIG_VALUE_1", ""),
                    Map.entry("GIT_CONFIG_KEY_2", "core.hooksPath"),
                    Map.entry("GIT_CONFIG_VALUE_2", "/dev/null"),
                    Map.entry("GIT_AUTHOR_NAME", authorName),
                    Map.entry("GIT_AUTHOR_EMAIL", authorEmail),
                    Map.entry("GIT_AUTHOR_DATE", iso),
                    Map.entry("GIT_COMMITTER_NAME", authorName),
                    Map.entry("GIT_COMMITTER_EMAIL", authorEmail),
                    Map.entry("GIT_COMMITTER_DATE", iso));
        }
    }

    private record Read(byte[] bytes, boolean truncated) {}

    /** Reads to the end, so that Git does not block, and keeps no more than {@code max} bytes. */
    private static java.util.function.Supplier<Read> reader(InputStream stream, int max) {
        var holder = new Read[1];
        var thread = Thread.startVirtualThread(() -> {
            try (stream) {
                var bytes = stream.readNBytes(max);
                var beyond = stream.transferTo(OutputStream.nullOutputStream());
                holder[0] = new Read(bytes, beyond > 0);
            } catch (IOException e) {
                holder[0] = new Read(new byte[0], false);
            }
        });
        return () -> {
            try {
                thread.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return holder[0] == null ? new Read(new byte[0], false) : holder[0];
        };
    }

    private static void delete(Path directory) {
        try (var files = Files.walk(directory)) {
            for (var file : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(file);
            }
        } catch (IOException _) {
            // Nothing in it is a secret: the credential was never written to a file.
        }
    }
}
