package dev.asf.toolgateway.adapter.sandbox;

import dev.asf.agentexecution.api.RunGrant;
import dev.asf.execution.api.Command;
import dev.asf.execution.api.CommandResult;
import dev.asf.execution.api.SandboxException;
import dev.asf.toolgateway.core.ContextUnreadableException;
import dev.asf.toolgateway.core.domain.model.SourceFile;
import dev.asf.toolgateway.core.domain.port.RunSource;
import dev.asf.toolgateway.core.domain.port.RunSources;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads the repository of a run from the Git objects of {@code HEAD} in its sandbox, never from the working tree.
 * In a sandbox that no agent has used, {@code HEAD} is the repository without the change of the work item, and the
 * index holds that change. Nothing here writes to either.
 */
public final class SandboxRunSources implements RunSources {

    private static final Duration TIME_LIMIT = Duration.ofSeconds(30);

    /** The most that the sandbox service returns of one command. */
    private static final int MAX_OUTPUT_BYTES = 2_000_000;

    /** File content that is asked for in one command, which leaves room for the headers. */
    private static final long BATCH_BYTES = 1_500_000;

    private static final int BATCH_FILES = 500;

    private final Workspace workspace;
    private final Duration timeLimit;

    public SandboxRunSources(Workspace workspace) {
        this(workspace, TIME_LIMIT);
    }

    SandboxRunSources(Workspace workspace, Duration timeLimit) {
        this.workspace = workspace;
        this.timeLimit = timeLimit;
    }

    @Override
    public RunSource open(RunGrant grant) {
        try {
            workspace.open(grant);
        } catch (SandboxException e) {
            throw translate(e);
        }
        return new Source(grant, System.nanoTime() + timeLimit.toNanos());
    }

    /** A rejected request will not succeed later either; everything else is for another attempt. */
    private static RuntimeException translate(SandboxException e) {
        return e.reason() == SandboxException.Reason.REJECTED
                ? new ContextUnreadableException(e.getMessage(), e)
                : e;
    }

    private record Blob(String object, long size) {}

    private final class Source implements RunSource {

        private final RunGrant grant;
        private final long deadline;
        private Map<String, Blob> blobs;

        private Source(RunGrant grant, long deadline) {
            this.grant = grant;
            this.deadline = deadline;
        }

        @Override
        public String commit() {
            return git(null, "rev-parse", "HEAD").strip();
        }

        @Override
        public List<String> files() {
            return List.copyOf(blobs().keySet());
        }

        @Override
        public Set<String> changedPaths() {
            var changed = git(null, "diff", "--cached", "--name-only", "-z", "--no-renames", "--no-ext-diff", "HEAD");
            var paths = new LinkedHashSet<String>();
            for (var path : changed.split("\0")) {
                if (!path.isEmpty()) {
                    paths.add(path);
                }
            }
            return paths;
        }

        @Override
        public Map<String, SourceFile> read(List<String> paths) {
            var files = new HashMap<String, SourceFile>();
            var batch = new ArrayList<String>();
            var size = 0L;
            for (var path : paths) {
                var blob = blobs().get(path);
                if (!batch.isEmpty() && (batch.size() == BATCH_FILES || size + blob.size() > BATCH_BYTES)) {
                    read(batch, files);
                    batch.clear();
                    size = 0;
                }
                batch.add(path);
                size += blob.size();
            }
            if (!batch.isEmpty()) {
                read(batch, files);
            }
            return files;
        }

        private void read(List<String> paths, Map<String, SourceFile> files) {
            var blobs = paths.stream().map(path -> blobs().get(path)).toList();
            var objects = blobs.stream().map(Blob::object).toList();
            // Of the bytes, which the text of a file that is not UTF-8 does not give back.
            var arguments = new ArrayList<>(List.of(
                    "sh", "-c", "for object; do git cat-file blob \"$object\" | sha256sum; done", "sh"));
            arguments.addAll(objects);
            var hashes = execute(null, arguments).stdout().lines().toList();
            if (hashes.size() != paths.size()) {
                throw new ContextUnreadableException("Could not read the files of the repository");
            }
            List<String> texts;
            // A single file may be larger than the output of a command, which then lacks its middle.
            if (paths.size() == 1) {
                texts = List.of(execute(null, List.of("git", "cat-file", "blob", objects.getFirst()), true).stdout());
            } else {
                texts = split(git(String.join("\n", objects) + "\n", "cat-file", "--batch"), blobs);
            }
            for (var i = 0; i < paths.size(); i++) {
                var sha256 = hashes.get(i).split(" ", 2)[0];
                files.put(paths.get(i), new SourceFile(texts.get(i), blobs.get(i).size(), sha256));
            }
        }

        /**
         * The contents in what {@code cat-file --batch} wrote. Each follows a line with its object and size. They
         * are found by those lines and not by the sizes, which count bytes that the text may not have kept.
         */
        private List<String> split(String output, List<Blob> blobs) {
            var starts = new int[blobs.size()];
            var ends = new int[blobs.size()];
            var from = 0;
            for (var i = 0; i < blobs.size(); i++) {
                var header = "%s blob %d\n".formatted(blobs.get(i).object(), blobs.get(i).size());
                var at = output.indexOf(header, from);
                if (at < 0) {
                    throw new ContextUnreadableException("Could not read the files of the repository");
                }
                starts[i] = at + header.length();
                if (i > 0) {
                    ends[i - 1] = at - 1;
                }
                from = starts[i];
            }
            ends[blobs.size() - 1] = output.length() - 1;
            var texts = new ArrayList<String>();
            for (var i = 0; i < blobs.size(); i++) {
                texts.add(output.substring(starts[i], Math.max(starts[i], ends[i])));
            }
            return texts;
        }

        private Map<String, Blob> blobs() {
            if (blobs == null) {
                blobs = new LinkedHashMap<>();
                for (var entry : git(null, "ls-tree", "-r", "-z", "-l", "--full-tree", "HEAD").split("\0")) {
                    var tab = entry.indexOf('\t');
                    if (tab < 0) {
                        continue;
                    }
                    var fields = entry.substring(0, tab).split(" +");
                    // Regular files only: a link (120000) holds a path, and a submodule (160000) no content.
                    if (fields[0].startsWith("100")) {
                        blobs.put(entry.substring(tab + 1), new Blob(fields[2], Long.parseLong(fields[3])));
                    }
                }
            }
            return blobs;
        }

        private String git(String stdin, String... arguments) {
            var command = new ArrayList<>(List.of("git"));
            command.addAll(List.of(arguments));
            return execute(stdin, command).stdout();
        }

        private CommandResult execute(String stdin, List<String> arguments) {
            return execute(stdin, arguments, false);
        }

        private CommandResult execute(String stdin, List<String> arguments, boolean mayBeCut) {
            var left = Duration.ofNanos(deadline - System.nanoTime());
            if (left.toMillis() <= 0) {
                throw tooSlow();
            }
            CommandResult result;
            try {
                result = workspace.execute(grant, new Command(arguments, stdin, left, MAX_OUTPUT_BYTES));
            } catch (SandboxException e) {
                throw translate(e);
            }
            if (result.timedOut()) {
                throw tooSlow();
            }
            if (result.exitCode() != 0) {
                throw new ContextUnreadableException(
                        "Reading the repository failed with exit code " + result.exitCode());
            }
            if (result.truncated() && !mayBeCut) {
                throw new ContextUnreadableException("The repository is too large to read for a context pack");
            }
            return result;
        }

        private ContextUnreadableException tooSlow() {
            return new ContextUnreadableException(
                    "Reading the repository took longer than %d seconds".formatted(timeLimit.toSeconds()));
        }
    }
}
