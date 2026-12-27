package dev.asf.preview.core;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.execution.api.ApplicationStart;
import dev.asf.execution.api.ApplicationStarted;
import dev.asf.execution.api.ChangeSet;
import dev.asf.execution.api.Command;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxApplication;
import dev.asf.execution.api.SandboxId;
import dev.asf.execution.api.SandboxSpec;
import dev.asf.preview.core.domain.model.Generation;
import dev.asf.preview.core.domain.model.Preview;
import dev.asf.preview.core.domain.model.PreviewRule;
import dev.asf.preview.core.domain.port.PreviewRepository;
import java.time.Clock;
import java.time.Duration;

/** Starts the application of one generation in its sandbox. */
public class Launcher {

    static final int MAX_OUTPUT = 10_000;
    private static final Duration BUILD_TIMEOUT = Duration.ofMinutes(10);
    /** The sandbox also ends without the factory, a little after the preview. */
    private static final Duration MARGIN = Duration.ofMinutes(5);

    private final SandboxApi sandboxes;
    private final PreviewRepository previews;
    private final Clock clock;

    public Launcher(SandboxApi sandboxes, PreviewRepository previews, Clock clock) {
        this.sandboxes = sandboxes;
        this.previews = previews;
        this.clock = clock;
    }

    public static SandboxId sandbox(Preview preview, int generation) {
        return new SandboxId(Generation.sandboxOf(preview.id(), generation), 1);
    }

    /** How the start ended: {@code failure} is null if the application answers. */
    public record Result(String failure, String output) {}

    /** @throws dev.asf.execution.api.SandboxException if there is no sandbox for it */
    public Result launch(Preview preview, int generation, PreviewRule rule, CodeChange change) {
        var id = sandbox(preview, generation);
        var left = Duration.between(clock.instant(), preview.endsAt());
        sandboxes.create(new SandboxSpec(
                id,
                preview.repository(),
                new ChangeSet(change.baseCommit(), change.patch(), change.threeWay()),
                new SandboxApplication(rule.port(), (left.isNegative() ? Duration.ZERO : left).plus(MARGIN))));
        if (!rule.build().isEmpty()) {
            var build = sandboxes.run(id, new Command(rule.build(), null, BUILD_TIMEOUT, 100_000));
            previews.recordEgress(preview.id(), generation, build.egress());
            if (build.timedOut() || build.exitCode() != 0) {
                return new Result(
                        build.timedOut()
                                ? "The build did not end within 10 minutes"
                                : "The build failed with exit code " + build.exitCode(),
                        end(build.stdout() + "\n" + build.stderr()));
            }
        }
        var started = sandboxes.startApplication(
                id, new ApplicationStart(rule.start(), rule.ready(), rule.startTimeout()));
        return switch (started.outcome()) {
            case READY -> new Result(null, null);
            case ENDED -> new Result(
                    "The application ended with exit code " + started.exitCode(), end(started.output()));
            case NOT_READY -> new Result(
                    "The application was not ready within " + rule.startTimeout().toSeconds() + " seconds",
                    end(started.output()));
        };
    }

    private static String end(String output) {
        return output.length() > MAX_OUTPUT ? output.substring(output.length() - MAX_OUTPUT) : output;
    }
}
