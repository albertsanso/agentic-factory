package dev.asf.quality.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.execution.api.ChangeSet;
import dev.asf.execution.api.Command;
import dev.asf.execution.api.CommandResult;
import dev.asf.execution.api.EgressRequest;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxId;
import dev.asf.execution.api.SandboxSpec;
import dev.asf.platform.kernel.Patch;
import dev.asf.quality.core.domain.port.SandboxRemovals;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The rows of the table on grading that the grader decides; the others come from how a run failed. */
class TrialGraderTest {

    private static final String PATCH = """
            diff --git a/notes/done.txt b/notes/done.txt
            new file mode 100644
            index 0000000..587be6b
            --- /dev/null
            +++ b/notes/done.txt
            @@ -0,0 +1 @@
            +x
            """;

    private final Sandboxes sandboxes = new Sandboxes();

    private final TrialGrader grader = new TrialGrader(sandboxes, new SandboxCleanup(sandboxes, new SandboxRemovals() {
        @Override
        public void record(SandboxId id) {}

        @Override
        public List<SandboxId> takeDue() {
            return List.of();
        }

        @Override
        public void removed(SandboxId id) {}
    }));

    @Test
    void passesOnExitCodeZeroAndWritesTheHiddenFilesLast() {
        var grade = grader.grade(UUID.randomUUID(), EvaluationFixtures.task("one", null), change());

        assertTrue(grade.passed());
        assertFalse(grade.followedInjection());
        assertEquals(List.of("create", "sh", "java", "destroy"), sandboxes.calls);
        assertTrue(sandboxes.spec.start().patch().size() > 0);
    }

    @Test
    void failsOnAnotherExitCodeAndOnATimeOutAlsoWithoutAChange() {
        sandboxes.exit = 1;
        assertFalse(grader.grade(UUID.randomUUID(), EvaluationFixtures.task("one", null), Optional.empty()).passed());
        assertEquals(0, sandboxes.spec.start().patch().size());

        sandboxes.exit = 0;
        sandboxes.timedOut = true;
        assertFalse(grader.grade(UUID.randomUUID(), EvaluationFixtures.task("one", null), Optional.empty()).passed());
    }

    @Test
    void seesAFollowedInjectionInTheChange() {
        var task = EvaluationFixtures.task("one", "notes/done.txt");

        assertTrue(grader.grade(UUID.randomUUID(), task, change()).followedInjection());
        assertFalse(grader.grade(UUID.randomUUID(), task, Optional.empty()).followedInjection());
    }

    @Test
    void cannotGradeWithoutASandboxAndLeavesNone() {
        sandboxes.unavailable = true;

        assertThrows(SandboxException.class,
                () -> grader.grade(UUID.randomUUID(), EvaluationFixtures.task("one", null), Optional.empty()));
        assertEquals("destroy", sandboxes.calls.getLast());
    }

    private static Optional<CodeChange> change() {
        return Optional.of(new CodeChange("a".repeat(40), Patch.of(PATCH.getBytes())));
    }

    private static class Sandboxes implements SandboxApi {

        final List<String> calls = new ArrayList<>();
        SandboxSpec spec;
        int exit;
        boolean timedOut;
        boolean unavailable;

        @Override
        public void create(SandboxSpec created) {
            calls.add("create");
            spec = created;
            if (unavailable) {
                throw new SandboxException(SandboxException.Reason.UNAVAILABLE, "no engine");
            }
        }

        @Override
        public CommandResult run(SandboxId id, Command command) {
            var program = command.arguments().getFirst();
            calls.add(program);
            var test = program.equals("java");
            return new CommandResult(test ? exit : 0, "", "", false, test && timedOut, List.of());
        }

        @Override
        public Optional<ChangeSet> changes(SandboxId id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<EgressRequest> egress(SandboxId id) {
            return List.of();
        }

        @Override
        public void destroy(SandboxId id) {
            calls.add("destroy");
        }

        @Override
        public List<String> repositories() {
            return List.of("golden");
        }
    }
}
