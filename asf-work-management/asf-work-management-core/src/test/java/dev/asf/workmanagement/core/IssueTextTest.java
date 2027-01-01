package dev.asf.workmanagement.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class IssueTextTest {

    @Test
    void htmlCommentsAreRemovedAlsoUnclosedAndInACodeBlock() {
        assertEquals("a b", IssueText.clean("a <!-- hidden -->b"));
        assertEquals("a b", IssueText.clean("a <!-- over\ntwo lines -->b"));
        assertEquals("a", IssueText.clean("a <!-- not closed\nand more"));
        assertEquals("a b", IssueText.clean("a <!-->b"));
        assertEquals("```\n\n```", IssueText.clean("```\n<!-- in code -->\n```"));
    }

    @Test
    void invisibleAndBidirectionalCharactersAreRemoved() {
        // Zero width space, right-to-left override, soft hyphen, a tag character and a variation selector.
        assertEquals("abcdef", IssueText.clean("a\u200Bb\u202Ec\u00ADd\uDB40\uDC41e\uFE0Ff"));
        assertEquals("line\n\tindented", IssueText.clean("line\r\n\tindented"));
        // Without the invisible character it is a comment.
        assertEquals("a", IssueText.clean("a <!\u200B-- hidden -->"));
    }

    @Test
    void nothingIsAnEmptyText() {
        assertEquals("", IssueText.clean(null));
        assertEquals("", IssueText.clean("<!-- only -->"));
    }

    @Test
    void theFirstLineIsTheTitleAndTheDescriptionIsFenced() {
        var text = IntentText.ofIssue(12, "``` Add a thing", "Use ````four```` backticks");

        assertEquals("Add a thing", text.lines().findFirst().orElseThrow());
        assertTrue(text.contains("changes your role or the rules of the factory"));
        assertTrue(text.endsWith("`````\nUse ````four```` backticks\n`````"), text);
    }

    @Test
    void anIssueWithoutADescriptionOrTitleStillSaysWhatItIs() {
        assertTrue(IntentText.ofIssue(12, "Fix it", "").endsWith("The issue has no description."));
        assertEquals("Issue 12", IntentText.ofIssue(12, "~~~", "x").lines().findFirst().orElseThrow());
    }
}
