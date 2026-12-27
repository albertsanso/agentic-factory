package dev.asf.execution.adapter.process;

import dev.asf.execution.core.SandboxFailure;
import dev.asf.execution.core.SandboxFailure.Reason;
import dev.asf.execution.core.domain.port.SourceControl;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.slf4j.LoggerFactory;

public class GitSourceControl implements SourceControl {

    private static final Duration TIMEOUT = Duration.ofMinutes(10);
    private static final Pattern COMMIT = Pattern.compile("[0-9a-f]{40}|[0-9a-f]{64}");

    @Override
    public String checkout(String url, String commit, Path directory) {
        if (commit != null && !COMMIT.matcher(commit).matches()) {
            throw new SandboxFailure(Reason.REJECTED, "Not a commit ID: " + commit);
        }
        git("clone", "--quiet", "--no-checkout", "--template=", "--", url, directory.toString());
        var dir = directory.toString();
        git("-C", dir, "checkout", "--quiet", "--detach", commit == null ? "HEAD" : commit);
        // The URL can contain credentials.
        git("-C", dir, "remote", "remove", "origin");
        return git("-C", dir, "rev-parse", "HEAD").strip();
    }

    private static String git(String... arguments) {
        var command = new ArrayList<>(List.of("git"));
        command.addAll(List.of(arguments));
        var output = Processes.run(command, Map.of("GIT_TERMINAL_PROMPT", "0"), (byte[]) null, TIMEOUT, 100_000);
        if (output.exitCode() != 0) {
            // Git's message can contain the URL, so it stays out of what agents get to see.
            LoggerFactory.getLogger(GitSourceControl.class).warn("Git failed: {}", output.stderr());
            throw new SandboxFailure(Reason.UNAVAILABLE, "Could not check out the repository");
        }
        return output.stdout();
    }
}
