package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.Patch;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CodeChangeTest {

    @Test
    void theSameChangeHasTheSameDigest() {
        assertEquals(new CodeChange("abc", Patch.of("patch".getBytes())).digest(), new CodeChange("abc", Patch.of("patch".getBytes())).digest());
        assertTrue(new CodeChange("abc", Patch.of("patch".getBytes())).digest().matches("[0-9a-f]{64}"));
    }

    @Test
    void anotherBaseCommitOrPatchGivesAnotherDigest() {
        var digest = new CodeChange("abc", Patch.of("patch".getBytes())).digest();

        assertNotEquals(digest, new CodeChange("abd", Patch.of("patch".getBytes())).digest());
        assertNotEquals(digest, new CodeChange("abc", Patch.of("patch ".getBytes())).digest());
        assertNotEquals(digest, new CodeChange("abcp", Patch.of("atch".getBytes())).digest());
    }

    /** Computed by the release that carried patches as text, which hashed their UTF-8 form: approvals name it. */
    @Test
    void aChangeThatIsValidUtf8KeepsTheDigestOfEarlierReleases() {
        assertEquals("4e141f19a1fd27255360de1a78cd615dbdf1f26dfa24b425e4fdb41b92188dc9", new CodeChange("abc", Patch.of("+caf\u00e9\n".getBytes(StandardCharsets.UTF_8))).digest());
    }

    @Test
    void theBytesOfThePatchCountAsTheyAre() {
        assertNotEquals(
                new CodeChange("abc", Patch.of(new byte[] {(byte) 0xE9})).digest(),
                new CodeChange("abc", Patch.of(new byte[] {(byte) 0xEA})).digest());
    }
}
