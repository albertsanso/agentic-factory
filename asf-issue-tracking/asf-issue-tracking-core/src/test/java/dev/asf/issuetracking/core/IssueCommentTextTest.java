package dev.asf.issuetracking.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.issuetracking.core.CommentContent.Question;
import dev.asf.issuetracking.core.CommentContent.QuestionState;
import dev.asf.platform.kernel.WorkItemId;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class IssueCommentTextTest {

    private final IssueCommentText text = new IssueCommentText(new PortalAddress("https://factory.example"));
    private final WorkItemId id = new WorkItemId(new UUID(0, 1));

    private String question(String question) {
        return text.write(new Question("ann", id, question, QuestionState.OPEN));
    }

    @Test
    void mentionsReferencesImagesAndBackticksStayInTheFence() {
        var agent = "Ask @bob about #5 ![x](https://evil.example/x.png)\n````\n@carol";

        var written = question(agent);

        assertTrue(written.contains("Written by an agent:\n`````\n" + agent + "\n`````\n"), written);
        assertTrue(written.startsWith("@ann The work needs an answer."));
    }

    @Test
    void aQuestionOverTheLimitIsCutNotThroughACharacter() {
        var written = question("a".repeat(IssueCommentText.MAX_QUESTION - 1) + "\uD83D\uDE00" + "tail");

        assertFalse(written.contains("tail"));
        assertFalse(written.contains("\uD83D"));
        assertTrue(written.contains("[cut; the work item shows all of it]"));
    }
}
