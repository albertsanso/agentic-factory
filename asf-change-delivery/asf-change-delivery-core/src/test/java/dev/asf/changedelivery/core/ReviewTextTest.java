package dev.asf.changedelivery.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.changedelivery.core.domain.model.ImportedPullRequest;
import dev.asf.changedelivery.core.domain.model.PullRequestReview;
import dev.asf.governance.api.GateRecord;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ReviewTextTest {

    private static final WorkItemId ID = new WorkItemId(new UUID(0, 1));
    private static final ImportedPullRequest IMPORTED = new ImportedPullRequest("abc123", "base", "t", "d", "a");

    @TempDir
    Path directory;

    @Test
    void takesTheLinesThatGitShowsOnTheNewSide() throws Exception {
        git("init", "--quiet", "--initial-branch=main");
        var numbered = new StringBuilder();
        for (int i = 1; i <= 30; i++) {
            numbered.append("line ").append(i).append('\n');
        }
        write("A.txt", numbered.toString());
        write("gone.txt", "x\n");
        write("\u00e9.txt", "one\n");
        git("add", "-A");
        git("commit", "--quiet", "-m", "base");
        write("A.txt", numbered.toString().replace("line 10\n", "line ten\n+++ not a header\n"));
        Files.delete(directory.resolve("gone.txt"));
        write("\u00e9.txt", "one\ntwo\n");
        write("new.txt", "first\nsecond");
        git("add", "-A");

        var lines = DiffLines.of(git("diff", "--cached", "--no-renames", "--src-prefix=a/", "--dst-prefix=b/")
                .getBytes(StandardCharsets.UTF_8));

        assertEquals(Set.of(7, 8, 9, 10, 11, 12, 13, 14), lines.get("A.txt"));
        assertEquals(Set.of(1, 2), lines.get("new.txt"));
        assertEquals(Set.of(1, 2), lines.get("\u00e9.txt"));
        assertFalse(lines.containsKey("gone.txt"));
    }

    @Test
    void commentsOnShownLinesAndPutsTheRestInTheSummary() {
        var review = assessed(
                null,
                found("low", "A", 2, "on a line"),
                found("high", "A", 3, "also on a line"),
                found("medium", "A", 0, "about the file"),
                found("medium", "A", 99, "outside the hunks"),
                found("medium", "B", 2, "unknown file"));

        var text = compose(review, Map.of("A", Set.of(2, 3)), false);

        assertEquals(List.of(3, 2), text.comments().stream().map(c -> c.line()).toList());
        assertTrue(text.comments().getFirst().body().contains("also on a line"));
        assertTrue(text.comments().getFirst().body().contains("Consequence: c"));
        for (var inSummary : List.of("about the file", "outside the hunks", "unknown file")) {
            assertTrue(text.body().contains(inSummary), inSummary);
        }
        assertFalse(text.body().contains("also on a line"));
        assertTrue(text.body().contains("Reviewed commit: `abc123`."));
        assertTrue(text.body().contains("does not approve"));
        assertTrue(text.body().contains("Risk: tier 2"));
        assertTrue(text.body().contains("did not run"));
        assertTrue(text.body().contains("a test of it"));
        assertTrue(text.body().endsWith(ReviewText.marker(ID)));
    }

    @Test
    void countsWhatTheLimitsCut() {
        var findings = new ArrayList<PullRequestReview.NewFinding>();
        for (int i = 0; i < ReviewText.MAX_COMMENTS + 3; i++) {
            findings.add(found("low", "A", 1, "p" + i));
        }
        var review = assessed(null, findings.toArray(PullRequestReview.NewFinding[]::new));

        var text = compose(review, Map.of("A", Set.of(1)), false);

        assertEquals(ReviewText.MAX_COMMENTS, text.comments().size());
        assertTrue(text.body().contains("3 finding(s) are not shown"), text.body());
        assertTrue(text.body().length() <= PullRequestDescription.MAX_BODY);
    }

    @Test
    void stillOpenFindingsAreOnlyInTheSummaryAndFixedOnesOnlyCounted() {
        var first = assessed(null, found("low", "A", 1, "still here"), found("low", "A", 1, "was repaired"));
        first.posted(new RunId(new UUID(0, 2)), "url");
        var second = requested(first);
        second.imported(IMPORTED);
        second.assess(List.of(new PullRequestReview.RoleReport("reviewer", List.of(), Set.of(2))));

        var text = compose(second, Map.of("A", Set.of(1)), true);

        assertTrue(text.comments().isEmpty());
        assertTrue(text.body().contains("still here"));
        assertFalse(text.body().contains("was repaired"));
        assertTrue(text.body().contains("1 earlier finding(s) fixed"));
        assertTrue(text.body().contains("Newer commits were pushed since"));
    }

    @Test
    void saysThatNothingWasFound() {
        var text = compose(assessed(null), Map.of(), false);

        assertTrue(text.body().contains("found nothing"));
        assertTrue(text.body().contains("checked it all"));
        assertFalse(text.body().contains("Newer commits"));
    }

    @Test
    void defusesMentionsReferencesAndClosingKeywords() {
        var review = assessed(
                null, found("low", "A", 1, "ask @octocat, fixes #12 and `unpaired @team <!-- hidden"));

        var comment = compose(review, Map.of("A", Set.of(1)), false).comments().getFirst().body();

        // Nothing that the platform acts on stands outside a code span.
        var outside = Pattern.compile("`[^`]*`").matcher(comment).replaceAll("");
        assertFalse(outside.contains("@octocat"), comment);
        assertFalse(outside.contains("#12"), comment);
        assertFalse(outside.contains("@team"), comment);
        assertFalse(comment.contains("<!--"), comment);
    }

    private static ReviewText.Text compose(
            PullRequestReview review, Map<String, Set<Integer>> lines, boolean newer) {
        var risk = new GateRecord.Assessment(
                new RiskTier(2), List.of(new GateRecord.Reason("path", new RiskTier(2), List.of("A"), "by @x")));
        return ReviewText.compose(
                review, risk, List.of(new ReviewText.Checked("reviewer", "checked it all")),
                review.findings().isEmpty() ? List.of() : List.of("a test of it"), lines, newer);
    }

    private static PullRequestReview requested(PullRequestReview previous) {
        return PullRequestReview.request(ID, "demo", "acme/demo", 7, "url", previous, Instant.EPOCH);
    }

    private static PullRequestReview assessed(
            PullRequestReview previous, PullRequestReview.NewFinding... findings) {
        var review = requested(previous);
        review.imported(IMPORTED);
        review.assess(List.of(new PullRequestReview.RoleReport("reviewer", List.of(findings), Set.of())));
        return review;
    }

    private static PullRequestReview.NewFinding found(String severity, String path, int line, String problem) {
        return new PullRequestReview.NewFinding(severity, "correctness", path, line, problem, "c");
    }

    private void write(String name, String content) throws Exception {
        Files.writeString(directory.resolve(name), content);
    }

    private String git(String... arguments) throws Exception {
        var command = new ArrayList<>(List.of("git", "-c", "user.name=t", "-c", "user.email=t@example.test"));
        command.addAll(List.of(arguments));
        var process = new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true).start();
        var output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor(), output);
        return output;
    }
}
