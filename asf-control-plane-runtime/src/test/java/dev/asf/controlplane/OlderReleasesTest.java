package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.execution.api.ChangeSet;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * What processes of the release before rework rounds send, read by this one: they know no {@code threeWay}. With the
 * strictest settings of Jackson, which refuse a missing primitive.
 */
class OlderReleasesTest {

    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void changesOfAnOlderExecutionAreNoThreeWayMerge() {
        var changes = json.readValue("{\"baseCommit\":\"abc\",\"patch\":\"diff\"}", ChangeSet.class);

        assertThat(changes).isEqualTo(new ChangeSet("abc", "diff", false));
    }

    @Test
    void aStartingPointOfAnOlderControlPlaneIsNoThreeWayMerge() {
        var change = json.readValue("{\"baseCommit\":\"abc\",\"patch\":\"diff\"}", CodeChange.class);

        assertThat(change).isEqualTo(new CodeChange("abc", "diff", false));
    }
}
