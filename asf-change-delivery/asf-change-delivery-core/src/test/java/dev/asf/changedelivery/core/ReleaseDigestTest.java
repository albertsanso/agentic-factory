package dev.asf.changedelivery.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import dev.asf.changedelivery.core.domain.model.Release;
import dev.asf.changedelivery.core.domain.model.ReleaseBuild;
import dev.asf.changedelivery.core.domain.model.ReleaseContents;
import dev.asf.changedelivery.core.domain.model.ReleaseItem;
import dev.asf.changedelivery.core.domain.model.ReleaseRange;
import dev.asf.changedelivery.core.domain.model.ReleaseState;
import dev.asf.changedelivery.core.domain.model.Statement;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Each part of what approvers sign changes the digest. */
class ReleaseDigestTest {

    private static final Instant AT = Instant.parse("2026-12-01T10:00:00Z");
    private static final WorkItemId ITEM = new WorkItemId(new UUID(0, 1));

    /** The content of a release, one part of which each case changes. */
    private static final class Content {

        String version = "1.0";
        String head = "bbb";
        String workCommit = "c1";
        String outsideTitle = "A fix";
        String test = "ApiTest#limits";
        boolean covered = true;
        String statement = "Tried by hand";
        String notes = "Notes";
        ReleaseBuild.State build = ReleaseBuild.State.PASSED;
        String auditPack;

        String digest() {
            var contents = new ReleaseContents(
                    List.of(new ReleaseContents.Work(ITEM, 1, "https://pr/1", List.of(workCommit))),
                    List.of(new ReleaseContents.Outside(2, "https://pr/2", outsideTitle, "c2", "eve", List.of("c2"))),
                    List.of());
            var range = ReleaseRange.unread("api", "acme/api", "aaa", null)
                    .read("aaa", head, contents)
                    .built(new ReleaseBuild(build, List.of()));
            var release = Release.createExisting(
                    "shop", 1, version, ReleaseState.DRAFT, 1, "ann", AT, List.of(range),
                    List.of(new Statement(new UUID(0, 2), "eve", AT, statement, List.of("outside:api:#2"))),
                    false, notes, List.of());
            var item = new ReleaseItem(
                    ITEM, "Add a limit", null, null,
                    List.of(new ReleaseItem.Criterion("AC-1", "It limits", covered, List.of(test))));
            return ReleaseDigest.of(release, List.of(item), auditPack);
        }
    }

    @Test
    void theSameContentHasTheSameDigest() {
        assertEquals(new Content().digest(), new Content().digest());
    }

    @Test
    void everyPartChangesIt() {
        List<java.util.function.Consumer<Content>> changes = List.of(
                content -> content.version = "1.1",
                content -> content.head = "ccc",
                content -> content.workCommit = "c9",
                content -> content.outsideTitle = "Another fix",
                content -> content.test = "ApiTest#other",
                content -> content.covered = false,
                content -> content.statement = "Read the code",
                content -> content.notes = "Other notes",
                content -> content.build = ReleaseBuild.State.NONE,
                content -> content.auditPack = "manifest");
        var before = new Content().digest();

        for (var i = 0; i < changes.size(); i++) {
            var content = new Content();
            changes.get(i).accept(content);
            assertNotEquals(before, content.digest(), "change " + i);
        }
    }
}
