package dev.asf.changedelivery.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.changedelivery.core.domain.port.Workspace.Agreed;
import dev.asf.changedelivery.core.domain.port.Workspace.Conflict;
import dev.asf.changedelivery.core.domain.port.Workspace.Part;
import dev.asf.changedelivery.core.domain.port.Workspace.RedoneMerge;
import dev.asf.changedelivery.core.domain.port.Workspace.ResolvedFile;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Each word is a line. */
class ConflictResolutionTest {

    private static List<String> lines(String words) {
        return words.isEmpty() ? List.of() : List.of(words.split(" "));
    }

    private static Conflict conflict(String branch, String ancestor, String base) {
        return new Conflict(lines(branch), lines(ancestor), lines(base));
    }

    private static boolean keeps(List<Part> merged, String file) {
        return ConflictResolution.keepsTheChange(
                new RedoneMerge(true, List.of(new ResolvedFile("A.java", merged, lines(file)))));
    }

    private static boolean keeps(Conflict conflict, String resolution) {
        return keeps(List.of(new Agreed(lines("start")), conflict, new Agreed(lines("end"))),
                ("start " + resolution).strip() + " end");
    }

    @Test
    void aMergeWithoutConflictsMustBeAsGitMakesIt() {
        assertTrue(ConflictResolution.keepsTheChange(new RedoneMerge(true, List.of())));
        assertFalse(ConflictResolution.keepsTheChange(new RedoneMerge(false, List.of())));
    }

    @Test
    void aLineThatBothSidesReplaced() {
        var conflict = conflict("ours", "old", "theirs");

        assertTrue(keeps(conflict, "ours"));
        assertTrue(keeps(conflict, "ours theirs"));
        assertTrue(keeps(conflict, "theirs ours"));
        assertFalse(keeps(conflict, "theirs"), "the change was dropped");
        assertFalse(keeps(conflict, "both"), "a person wrote the line");
        assertFalse(keeps(conflict, "ours more"), "a person added a line");
        assertFalse(keeps(conflict, "ours old"), "the replaced line is back");
        assertFalse(keeps(conflict, "ours ours"), "the line is there twice");
        assertFalse(keeps(conflict, ""));
    }

    @Test
    void linesThatBothSidesAdded() {
        var conflict = conflict("a c", "", "b");

        assertTrue(keeps(conflict, "a b c"));
        assertTrue(keeps(conflict, "b a c"));
        assertFalse(keeps(conflict, "a b"));
        assertFalse(keeps(conflict, "c b a"), "a person changed the order");
    }

    @Test
    void aLineOfTheChangeThatTheBaseBranchAlsoAddedIsThereOnce() {
        assertTrue(keeps(conflict("a b", "", "a c"), "a b c"));
    }

    @Test
    void aLineThatTheBranchLeftAndTheBaseBranchRemovedMayBeGone() {
        assertTrue(keeps(conflict("keep ours", "keep old", "theirs"), "ours theirs"));
        assertTrue(keeps(conflict("keep ours", "keep old", "theirs"), "keep ours"));
    }

    @Test
    void linesThatTheBranchOnlyRemoved() {
        // The base branch rewrote the removed line: only the version of the branch removes it.
        assertTrue(keeps(conflict("", "old", "new"), ""));
        assertFalse(keeps(conflict("", "old", "new"), "new"));
        // The base branch added a line next to it.
        assertTrue(keeps(conflict("", "old", "old more"), "more"));
        assertFalse(keeps(conflict("", "old", "old more"), "old more"));
    }

    @Test
    void whatDoesNotConflictMustBeAsGitMergesIt() {
        List<Part> merged = List.of(new Agreed(lines("start")), conflict("ours", "old", "theirs"), new Agreed(lines("x end")));

        assertTrue(keeps(merged, "start ours x end"));
        assertFalse(keeps(merged, "changed ours x end"));
        assertFalse(keeps(merged, "start ours y end"));
        assertFalse(keeps(merged, "start ours x end more"));
        assertFalse(keeps(merged, "start ours"));
    }

    @Test
    void linesBetweenConflictsThatAlsoOccurInsideThem() {
        List<Part> merged = List.of(
                conflict("a } b", "old", "c"), new Agreed(lines("}")), conflict("d }", "old", "e"));

        assertTrue(keeps(merged, "a } b } d }"));
        assertTrue(keeps(merged, "c a } b } d } e"));
        assertFalse(keeps(merged, "a } b d }"));
        assertFalse(keeps(merged, "a } } d }"));
    }

    @Test
    void aConflictThatIsTooLargeIsNotJudged() {
        var many = Collections.nCopies(4000, "x");

        assertThrows(
                IllegalStateException.class,
                () -> keeps(List.of(new Conflict(many, many, lines("y"))), "y"));
    }
}
