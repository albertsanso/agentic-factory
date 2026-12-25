package dev.asf.agentexecution.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.PublishedVersion;
import dev.asf.agentexecution.core.domain.model.VersionApproval;
import java.util.List;
import org.junit.jupiter.api.Test;

class ToolScopeTest {

    private static final PublishedVersion READER = version("1.0.0", VersionApproval.NOT_NEEDED, "read_file");
    private static final PublishedVersion RUNNER = version("1.1.0", VersionApproval.NOT_NEEDED, "run_command");

    @Test
    void aToolThatNoVersionHadNeedsASecondPerson() {
        assertEquals(List.of("write_file"), additional("1.0.0", List.of(READER), "read_file", "write_file"));
    }

    @Test
    void theSameOrFewerToolsNeedNobody() {
        assertEquals(List.of(), additional("1.0.0", List.of(READER), "read_file"));
        assertEquals(List.of(), additional("1.0.0", List.of(READER)));
        // Of another version than the one it is based on.
        assertEquals(List.of(), additional("1.0.0", List.of(READER, RUNNER), "run_command"));
    }

    @Test
    void theToolsOfTwoVersionsCombinedNeedASecondPerson() {
        var both = new String[] {"read_file", "run_command"};

        // Named are those that are new to the version it is based on.
        assertEquals(List.of("run_command"), additional("1.0.0", List.of(READER, RUNNER), both));
        assertEquals(List.of("read_file"), additional("1.1.0", List.of(READER, RUNNER), both));
    }

    @Test
    void whatWasNotApprovedCountsForNothing() {
        var tools = new String[] {"read_file", "write_file"};
        for (var approval : List.of(VersionApproval.WAITING, VersionApproval.DECLINED)) {
            assertEquals(
                    List.of("write_file"),
                    additional("1.0.1000", List.of(READER, version("1.0.1000", approval, tools)), tools));
        }
        assertEquals(
                List.of(),
                additional(
                        "1.0.1000", List.of(READER, version("1.0.1000", VersionApproval.APPROVED, tools)), tools));
    }

    private static List<String> additional(String base, List<PublishedVersion> ofRole, String... tools) {
        return ToolScope.additional(List.of(tools), AgentVersionNumber.parse(base), ofRole);
    }

    private static PublishedVersion version(String number, VersionApproval approval, String... tools) {
        return InMemoryVersions.published("coder", number, approval, tools);
    }
}
