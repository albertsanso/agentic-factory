package dev.asf.changedelivery.github;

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
import java.util.List;
import java.util.Map;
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

    /**
     * @param git the Git program
     * @param githubUrl the address of the platform, for example {@code https://github.com}; repositories are
     *     {@code <githubUrl>/<owner>/<name>.git}
     * @param authorName who the commit comes from, for both author and committer
     */
    public GitWorkspace(String git, String githubUrl, String authorName, String authorEmail, Duration timeout) {
        this.git = git;
        this.githubUrl = githubUrl.replaceAll("/+$", "");
        this.authorName = authorName;
        this.authorEmail = authorEmail;
        this.timeout = timeout;
    }

    public GitWorkspace(String githubUrl) {
        this("git", githubUrl, "asf[bot]", "asf[bot]@users.noreply.github.com", Duration.ofMinutes(5));
    }

    @Override
    public String push(
            Credential credential,
            String repository,
            String baseCommit,
            String patch,
            String branch,
            String message,
            Instant date) {
        var token = ((GitHubCredential) credential).token();
        var url = githubUrl + "/" + repository + ".git";
        Path directory;
        try {
            directory = Files.createTempDirectory("asf-delivery-");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        try {
            var run = new Run(directory, token, date);
            run.git(null, "init", "--quiet", "--template=");
            var fetch = run.git(null, "fetch", "--quiet", "--depth=1", url, baseCommit);
            if (fetch.exit != 0) {
                throw fetchFailure(fetch, repository, baseCommit, token);
            }
            requireOk(run.git(null, "checkout", "--quiet", "--detach", "FETCH_HEAD"), "check out " + baseCommit, token);
            var apply = run.git(patch.getBytes(StandardCharsets.UTF_8), "apply", "--index", "--binary", "-");
            if (apply.exit != 0) {
                throw new DeliveryRefused("The change does not apply to the commit " + baseCommit + " of "
                        + repository + ": " + Redaction.summary(apply.stderr, token, 2));
            }
            requireOk(
                    run.git(message.getBytes(StandardCharsets.UTF_8), "commit", "--quiet", "--no-verify",
                            "--allow-empty-message", "-F", "-"),
                    "commit", token);
            var head = requireOk(run.git(null, "rev-parse", "HEAD"), "read the commit", token).stdout.strip();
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

    private record Result(int exit, String stdout, String stderr) {}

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
                var out = reader(process.getInputStream());
                var err = reader(process.getErrorStream());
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
                return new Result(process.exitValue(), out.get(), err.get());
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

    private static java.util.function.Supplier<String> reader(InputStream stream) {
        var holder = new String[1];
        var thread = Thread.startVirtualThread(() -> {
            try (stream) {
                holder[0] = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                holder[0] = "";
            }
        });
        return () -> {
            try {
                thread.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return holder[0] == null ? "" : holder[0];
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
