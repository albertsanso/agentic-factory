package dev.asf.toolgateway.core.application.buildcontextpack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.api.ContextPackReport;
import dev.asf.agentexecution.api.RunGrant;
import dev.asf.platform.kernel.RunId;
import dev.asf.toolgateway.core.ContextUnreadableException;
import dev.asf.toolgateway.core.domain.model.SourceFile;
import dev.asf.toolgateway.core.domain.port.RunSource;
import dev.asf.toolgateway.core.domain.port.RunSources;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class BuildContextPackCommandHandlerTest {

    private final List<ContextPackReport> recorded = new ArrayList<>();
    private boolean claimHeld = true;
    private RuntimeException ledgerFailure;

    private int opened;
    private RuntimeException openFailure;
    private RuntimeException readFailure;

    private final RunSources sources = _ -> {
        opened++;
        if (openFailure != null) {
            throw openFailure;
        }
        return new RunSource() {
            @Override
            public String commit() {
                return "abc";
            }

            @Override
            public List<String> files() {
                return List.of("AGENTS.md", "docs/adr/1.md", "src/a.c");
            }

            @Override
            public Set<String> changedPaths() {
                return Set.of("AGENTS.md");
            }

            @Override
            public Map<String, SourceFile> read(List<String> paths) {
                if (readFailure != null) {
                    throw readFailure;
                }
                var contents = Map.of(
                        "AGENTS.md", "Use tabs.\n",
                        "docs/adr/1.md", "---\nstatus: accepted\n---\n\n# A queue  \nBody\n");
                return paths.stream()
                        .collect(Collectors.toMap(path -> path, path -> new SourceFile(contents.get(path), 7, "f0")));
            }
        };
    };

    private final BuildContextPackCommandHandler handler = new BuildContextPackCommandHandler(sources, report -> {
        if (ledgerFailure != null) {
            throw ledgerFailure;
        }
        recorded.add(report);
        return claimHeld;
    });

    private String build(int limit) {
        var grant = new RunGrant(
                new RunId(new UUID(0, 1)), 2, "coder", "demo", null, false, List.of(), 500, List.of(), limit, "token");
        return (String) handler.handle(new BuildContextPackCommand(grant, "Do it")).getResponse();
    }

    @Test
    void recordsAndAnswersThePack() {
        var pack = build(1_000);

        assertTrue(pack.contains("Use tabs."));
        assertTrue(pack.contains("This is the file from before it."));
        assertTrue(pack.contains("- docs/adr/1.md: A queue\n"), pack);
        var report = recorded.getFirst();
        assertEquals("abc", report.commit());
        assertEquals(2, report.attempt());
        assertNull(report.reason());
        assertTrue(report.estimatedTokens() > 0);
        assertEquals(
                List.of("1 AGENTS.md", "3 (map)", "4 docs/adr/1.md"),
                report.parts().stream().map(part -> part.rank() + " " + part.path()).toList());
    }

    @Test
    void doesNotTouchTheSandboxForARunWithoutALimit() {
        assertEquals("", build(0));

        assertEquals(0, opened);
        assertEquals(List.of(), recorded);
    }

    @Test
    void goesOnWithoutAPackAndRecordsWhyWhenReadingFails() {
        readFailure = new ContextUnreadableException("Reading the repository took longer than 30 seconds");

        assertEquals("", build(1_000));

        var report = recorded.getFirst();
        assertEquals("abc", report.commit());
        assertEquals("Reading the repository took longer than 30 seconds", report.reason());
        assertEquals(List.of(), report.parts());
    }

    @Test
    void goesOnWithoutAPackWhenTheSandboxIsRejected() {
        openFailure = new ContextUnreadableException("Repository 'demo' is not configured");

        assertEquals("", build(1_000));

        assertNull(recorded.getFirst().commit());
        assertEquals("Repository 'demo' is not configured", recorded.getFirst().reason());
    }

    @Test
    void failsAndRecordsNothingWhenTheSandboxIsLostOrOutOfReach() {
        openFailure = new IllegalStateException("The execution service is unavailable");

        assertThrows(IllegalStateException.class, () -> build(1_000));
        assertEquals(List.of(), recorded);
    }

    @Test
    void answersNothingWhenTheRecordFails() {
        ledgerFailure = new IllegalStateException("The control plane is unavailable");
        assertThrows(IllegalStateException.class, () -> build(1_000));

        ledgerFailure = null;
        claimHeld = false;
        assertThrows(IllegalStateException.class, () -> build(1_000));
    }
}
