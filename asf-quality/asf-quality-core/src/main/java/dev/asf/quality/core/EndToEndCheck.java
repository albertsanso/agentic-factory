package dev.asf.quality.core;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.execution.api.ApplicationStart;
import dev.asf.execution.api.ApplicationStarted;
import dev.asf.execution.api.ChangeSet;
import dev.asf.execution.api.Command;
import dev.asf.execution.api.CommandResult;
import dev.asf.execution.api.EgressRequest;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxApplication;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxException.Reason;
import dev.asf.execution.api.SandboxId;
import dev.asf.execution.api.SandboxSpec;
import dev.asf.platform.kernel.Patch;
import dev.asf.platform.kernel.QualityCheck;
import dev.asf.quality.core.domain.model.CheckContext;
import dev.asf.quality.core.domain.model.CheckResult;
import dev.asf.quality.core.domain.model.Criterion;
import dev.asf.quality.core.domain.model.EndToEndRule;
import dev.asf.quality.core.domain.port.EndToEndRules;
import dev.asf.quality.core.domain.port.FactoryCheck;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Runs the end-to-end tests of a repository against its application with the change, both in one sandbox of the
 * repository. If a step fails, the same steps run once without the change: a failure there too is not the fault of
 * the change, and the check is broken. The criterion is no finding, so nobody can accept it.
 */
public class EndToEndCheck implements FactoryCheck {

    static final int MAX_OUTPUT = 10_000;
    private static final Duration STEP_TIMEOUT = Duration.ofMinutes(10);
    /** Build, start, tests and a margin. */
    private static final Duration LIFETIME = Duration.ofMinutes(30);
    private static final int MAX_REQUESTS_LISTED = 20;
    private static final String NAME = QualityCheck.END_TO_END.label();

    private final EndToEndRules rules;
    private final SandboxApi sandboxes;
    private final SandboxCleanup cleanup;

    public EndToEndCheck(EndToEndRules rules, SandboxApi sandboxes, SandboxCleanup cleanup) {
        this.rules = rules;
        this.sandboxes = sandboxes;
        this.cleanup = cleanup;
    }

    @Override
    public Set<QualityCheck> covers() {
        return Set.of(QualityCheck.END_TO_END);
    }

    /** A step that did not succeed; {@code what} says how, without its output. */
    private record Failure(String step, String what, String output) {}

    @Override
    public CheckResult run(CheckContext context) {
        var rule = rules.of(context.repository())
                .orElseThrow(() -> new CheckBrokenException(("The check '%s' cannot run: the repository '%s' does not "
                                + "say how to run end-to-end tests")
                        .formatted(NAME, context.repository())));
        var change = context.change().filter(c -> c.patch().size() > 0).orElse(null);
        if (change == null) {
            return new CheckResult(List.of(), List.of(criterion("no change", true)), null);
        }
        var requests = new LinkedHashSet<String>();
        var failure = run(context, rule, start(change), CheckSandboxes.END_TO_END_CHANGE, requests);
        if (failure == null) {
            return new CheckResult(List.of(), List.of(criterion("passed", true)), null, notes(requests), null);
        }
        var base = run(
                context,
                rule,
                new ChangeSet(change.baseCommit(), Patch.of(new byte[0])),
                CheckSandboxes.END_TO_END_BASE,
                new LinkedHashSet<>());
        if (base != null) {
            throw new CheckBrokenException("The check '%s' fails without the change too: %s %s"
                    .formatted(NAME, base.step(), base.what()));
        }
        var text = failure.output().length() > MAX_OUTPUT
                ? failure.output().substring(failure.output().length() - MAX_OUTPUT)
                : failure.output();
        return new CheckResult(
                List.of(),
                List.of(criterion("%s %s".formatted(failure.step(), failure.what()), false)),
                null,
                notes(requests),
                new CheckResult.MachineOutput("step '" + failure.step() + "'", text));
    }

    private static ChangeSet start(CodeChange change) {
        return new ChangeSet(change.baseCommit(), change.patch(), change.threeWay());
    }

    private static Criterion criterion(String measured, boolean met) {
        return new Criterion(NAME, "the end-to-end tests pass", measured, met);
    }

    private static List<String> notes(Set<String> requests) {
        if (requests.isEmpty()) {
            return List.of();
        }
        var listed = requests.stream().limit(MAX_REQUESTS_LISTED).map(r -> "- " + r).toList();
        var more = requests.size() > listed.size() ? "\n- and %d more".formatted(requests.size() - listed.size()) : "";
        return List.of("Requests of the end-to-end tests to other hosts:\n" + String.join("\n", listed) + more);
    }

    /** Null if every step succeeded. */
    private Failure run(
            CheckContext context, EndToEndRule rule, ChangeSet start, String what, Set<String> requests) {
        var verification = context.verification();
        var id = CheckSandboxes.id(verification.id(), what, verification.attempts());
        try {
            cleanup.beforeCreate(id);
            sandboxes.create(new SandboxSpec(
                    id, context.repository(), start, new SandboxApplication(rule.port(), LIFETIME)));
            var failure = steps(id, rule, requests);
            sandboxes.egress(id).forEach(request -> requests.add(described(request)));
            return failure;
        } catch (SandboxException e) {
            if (e.reason() == Reason.REJECTED) {
                throw new CheckBrokenException("The check '" + NAME + "' cannot run: " + e.getMessage());
            }
            throw new CheckUnavailableException("The check '" + NAME + "' has no sandbox: " + e.getMessage(), e);
        } finally {
            cleanup.destroy(id);
        }
    }

    private Failure steps(SandboxId id, EndToEndRule rule, Set<String> requests) {
        if (!rule.build().isEmpty()) {
            var build = command(id, rule.build(), requests);
            if (build.timedOut() || build.exitCode() != 0) {
                return failed("build", build);
            }
        }
        var started = sandboxes.startApplication(id, new ApplicationStart(rule.start(), rule.ready(), rule.startTimeout()));
        if (started.outcome() != ApplicationStarted.Outcome.READY) {
            var how = started.outcome() == ApplicationStarted.Outcome.ENDED
                    ? "failed: the application ended with exit code " + started.exitCode()
                    : "failed: the application was not ready within " + rule.startTimeout().toSeconds() + " seconds";
            return new Failure("start", how, started.output());
        }
        var tests = command(id, rule.tests(), requests);
        return tests.timedOut() || tests.exitCode() != 0 ? failed("tests", tests) : null;
    }

    private CommandResult command(SandboxId id, List<String> arguments, Set<String> requests) {
        var result = sandboxes.run(id, new Command(arguments, null, STEP_TIMEOUT, 100_000));
        result.egress().forEach(request -> requests.add(described(request)));
        return result;
    }

    private static Failure failed(String step, CommandResult result) {
        var how = result.timedOut()
                ? "failed: it did not end within 10 minutes"
                : "failed with exit code " + result.exitCode();
        var output = new ArrayList<String>();
        output.add(result.stdout());
        if (!result.stderr().isBlank()) {
            output.add(result.stderr());
        }
        return new Failure(step, how, String.join("\n", output));
    }

    private static String described(EgressRequest request) {
        var host = request.host().length() > 100 ? request.host().substring(0, 100) : request.host();
        return "%s:%d %s".formatted(host, request.port(), request.decision());
    }
}
