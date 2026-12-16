package dev.asf.agentexecution.api;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CodeChangeTest {

    @Test
    void theSameChangeHasTheSameDigest() {
        assertEquals(new CodeChange("abc", "patch").digest(), new CodeChange("abc", "patch").digest());
        assertTrue(new CodeChange("abc", "patch").digest().matches("[0-9a-f]{64}"));
    }

    @Test
    void anotherBaseCommitOrPatchGivesAnotherDigest() {
        var digest = new CodeChange("abc", "patch").digest();

        assertNotEquals(digest, new CodeChange("abd", "patch").digest());
        assertNotEquals(digest, new CodeChange("abc", "patch ").digest());
        assertNotEquals(digest, new CodeChange("abcp", "atch").digest());
    }

    @Test
    void aMissingThreeWayIsFalse() {
        assertFalse(new CodeChange("abc", "patch", null).threeWay());
        assertTrue(new CodeChange("abc", "patch", true).threeWay());
    }
}
