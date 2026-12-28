package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/** Delivers to a repository with a GitHub App, which a fake GitHub on this machine plays. Only Claude is fake. */
class PullRequestIT {

    private static FakeClaude claude;
    private static Factory factory;

    @TempDir
    static Path repositories;

    private static RestClient http;

    @BeforeAll
    static void startFactory() throws Exception {
        claude = new FakeClaude();
        factory = new Factory(claude.url(), repositories);
        factory.start();
        http = factory.api();
        // The file that the Coder of a round writes is there already, so that its change is an edit: a base branch
        // that edits the same line then conflicts, as Git can show it. (A file added on both sides it cannot.)
        factory.github().commit("acme/pr", "main", "src/main/Note.java", "class Note {}\n", "maintainer");
    }

    @AfterAll
    static void stopFactory() {
        if (factory != null) {
            factory.close();
        }
        claude.close();
    }

    @Test
    void anApprovedChangeBecomesOnePullRequestWithExactlyThePatch() throws Exception {
        var item = submit("pr", "Change code that somebody must look at, as a pull request");
        awaitStatus(item, "AWAITING_APPROVAL", 60);
        assertThat(factory.github().pullRequests("acme/pr")).noneMatch(pull -> pull.head().equals("asf/" + item));

        // The work item awaits approval a step before its gate opens.
        await().atMost(Duration.ofSeconds(30)).until(() -> factory.approve(item));
        awaitStatus(item, "IN_REVIEW", 60);

        var pulls = factory.github().pullRequests("acme/pr").stream()
                .filter(candidate -> candidate.head().equals("asf/" + item))
                .toList();
        assertThat(pulls).hasSize(1);
        var pull = pulls.getFirst();
        assertThat(pull.head()).isEqualTo("asf/" + item);
        assertThat(pull.base()).isEqualTo("main");
        var answer = http.get().uri("/work-items/{id}/pull-request", item).retrieve().body(JsonNode.class);
        assertThat(answer.path("status").asString()).isEqualTo("OPEN");
        assertThat(answer.path("number").asInt()).isEqualTo(pull.number());
        assertThat(answer.path("url").asString()).isEqualTo(pull.url());
        assertThat(factory.github().branches("acme/pr")).contains("asf/" + item, "main");

        // The branch holds the base and one commit with the patch that the control plane collected.
        var patch = http.get().uri("/work-items/{id}/changes", item).retrieve().body(String.class);
        var diff = git(factory.github().repository("acme/pr"), "diff", "main..asf/" + item);
        assertThat(patch).isNotBlank();
        for (var line : patch.lines().filter(l -> l.startsWith("+") && !l.startsWith("+++")).toList()) {
            assertThat(diff).contains(line);
        }
        assertThat(git(factory.github().repository("acme/pr"), "rev-list", "--count", "main..asf/" + item).strip())
                .isEqualTo("1");
        assertThat(factory.github().requests.stream().filter(r -> r.method().equals("POST")
                        && r.path().endsWith("/pulls")))
                .isNotEmpty();
    }

    @Test
    void documentationWithoutAGateIsDeliveredToo() throws Exception {
        var item = submit("pr", "Documentation intent: explain the greeting, as a pull request");

        awaitStatus(item, "IN_REVIEW", 60);

        assertThat(factory.github().pullRequests("acme/pr"))
                .anySatisfy(pull -> assertThat(pull.head()).isEqualTo("asf/" + item));
        assertThat(factory.github().branch("acme/pr", "asf/" + item)).isNotNull();
    }

    @Test
    void aTokenForAnotherRepositoryBlocksTheWorkItemUntilItIsFixed() throws Exception {
        factory.github().issueForRepository = "acme/other";
        String item;
        try {
            item = submit("pr", "Documentation intent: a token for the wrong repository");
            var blocked = awaitStatus(item, "BLOCKED", 60);
            assertThat(blocked.path("blockedReason").asString()).isNotBlank();
            assertThat(factory.github().branch("acme/pr", "asf/" + item)).isNull();
        } finally {
            factory.github().issueForRepository = null;
        }

        http.post().uri("/work-items/{id}/retry", item).retrieve().toBodilessEntity();
        awaitStatus(item, "IN_REVIEW", 60);
        assertThat(factory.github().branch("acme/pr", "asf/" + item)).isNotNull();
    }

    @Test
    void anExpiredTokenBlocksTheWorkItemToo() throws Exception {
        factory.github().issueExpired = true;
        String item;
        try {
            item = submit("pr", "Documentation intent: an expired token");
            awaitStatus(item, "BLOCKED", 60);
            assertThat(factory.github().branch("acme/pr", "asf/" + item)).isNull();
        } finally {
            factory.github().issueExpired = false;
        }

        http.post().uri("/work-items/{id}/retry", item).retrieve().toBodilessEntity();
        awaitStatus(item, "IN_REVIEW", 60);
    }

    @Test
    void aRepositoryWithoutGithubEndsWithThePatch() {
        var before = factory.github().pullRequests("acme/pr").size();
        var item = submit("demo", "Documentation intent: nobody opens a pull request");

        awaitStatus(item, "DONE", 60);

        assertThat(factory.github().pullRequests("acme/pr")).hasSize(before);
        var status = http.get()
                .uri("/work-items/{id}/pull-request", item)
                .exchange((_, response) -> response.getStatusCode().value());
        assertThat(status).isEqualTo(404);
    }

    // ---------------------------------------------------------------- the pull request is followed

    private static final String PLATFORM_REPOSITORY = "acme/pr";

    /** The work item of a repository with a pull request, in review: its gate approved, its pull request open. */
    private static String inReview(String text) {
        var item = submit("pr", text);
        awaitReview(item);
        return item;
    }

    /** Waits until the work item is in review, and approves what a gate asks on the way. */
    private static JsonNode awaitReview(String item) {
        return await().atMost(Duration.ofSeconds(150))
                .pollInterval(Duration.ofSeconds(1))
                .until(
                        () -> {
                            var shown = http.get().uri("/work-items/{id}", item).retrieve().body(JsonNode.class);
                            if (shown.path("status").asString().equals("AWAITING_APPROVAL")) {
                                factory.approve(item);
                            }
                            return shown;
                        },
                        shown -> shown.path("status").asString().equals("IN_REVIEW"));
    }

    private static JsonNode pullRequest(String item) {
        return http.get().uri("/work-items/{id}/pull-request", item).retrieve().body(JsonNode.class);
    }

    private static int number(String item) {
        return pullRequest(item).path("number").asInt();
    }

    /** Waits until the factory has returned this many pieces of feedback of the pull request. */
    private static JsonNode awaitFeedback(String item, int count) {
        return await().atMost(Duration.ofSeconds(120))
                .pollInterval(Duration.ofSeconds(1))
                .until(() -> pullRequest(item), shown -> shown.path("feedback").size() >= count);
    }

    private static String branch(String item) throws Exception {
        return factory.github().branch(PLATFORM_REPOSITORY, "asf/" + item);
    }

    private static String told(FakeClaude agent, String text) {
        return agent.requests.stream()
                .map(request -> request.path("messages").path(0).toString())
                .filter(task -> task.contains(text))
                .findFirst()
                .orElse(null);
    }

    @Test
    void aRequestedChangeAddsACommitOnTopOfWhatPeoplePushedAndThePersonWhoPushedDoesNotApprove() throws Exception {
        var item = inReview("Pull request intent: add a note, with a review");
        var first = branch(item);
        var person = factory.github().commit(PLATFORM_REPOSITORY, "asf/" + item, "notes.txt", "by a person\n", "committer-gh");
        factory.github().writer(PLATFORM_REPOSITORY, "reviewer-gh");
        factory.github().review(
                PLATFORM_REPOSITORY, number(item), "reviewer-gh", "CHANGES_REQUESTED", "Please rename the class.",
                new FakeGitHub.Comment("src/main/Note.java", 1, "Not this name"));

        var shown = awaitFeedback(item, 1);

        assertThat(shown.path("feedback").get(0).path("kinds").get(0).asString()).isEqualTo("REVIEW");
        // A round runs, and the gate after it waits for somebody who did not write to the branch.
        awaitStatus(item, "AWAITING_APPROVAL", 120);
        var gate = await().atMost(Duration.ofSeconds(30))
                .until(
                        () -> http.get().uri("/work-items/{id}/gates", item).retrieve().body(JsonNode.class).get(0),
                        g -> g.path("status").asString().equals("OPEN"));
        assertThat(gate.path("authors").get(0).asString()).isEqualTo("committer-gh");
        // Not on the list of the one who committed, but on that of another approver.
        assertThat(waitingFor(factory.committerToken())).doesNotContain(item);
        assertThat(waitingFor(factory.approverToken("code-owner"))).contains(item);
        var refused = factory.client(Factory.Service.CONTROL_PLANE)
                .build()
                .post()
                .uri("/gates/{id}/approve", gate.path("id").asString())
                .header("Authorization", "Bearer " + factory.committerToken())
                .body(Map.of("role", "code-owner", "change", gate.path("change").asString()))
                .exchange((_, response) -> response.getStatusCode().value());
        assertThat(refused).isEqualTo(403);
        awaitReview(item);

        var after = pullRequest(item);
        assertThat(after.path("status").asString()).isEqualTo("OPEN");
        var repository = factory.github().repository(PLATFORM_REPOSITORY);
        // The first commit, the person's, and one of the round on top, in the same pull request.
        assertThat(git(repository, "rev-list", "--count", "main..asf/" + item).strip()).isEqualTo("3");
        assertThat(git(repository, "rev-parse", "asf/" + item + "^").strip()).isEqualTo(person);
        git(repository, "merge-base", "--is-ancestor", first, "asf/" + item);
        assertThat(git(repository, "show", "asf/" + item + ":notes.txt")).isEqualTo("by a person\n");
        assertThat(factory.github().pullRequests(PLATFORM_REPOSITORY).stream()
                        .filter(pull -> pull.head().equals("asf/" + item)))
                .hasSize(1);
        assertThat(told(claude, "Review by @reviewer-gh")).isNotNull();
        // Nobody forced a push.
        assertThat(factory.github().requests.stream().filter(r -> r.path().contains("force"))).isEmpty();
    }

    @Test
    void aFileThatIsNotUtf8AndThatAPersonCommittedKeepsItsBytesThroughARound() throws Exception {
        var item = inReview("Pull request intent: add a note, next to a legacy file");
        var content = "caf\u00e9 d\u00e9j\u00e0 \u00c5\n".getBytes(StandardCharsets.ISO_8859_1);
        var person = factory.github().commit(PLATFORM_REPOSITORY, "asf/" + item, "legacy.txt", content, "committer-gh");
        factory.github().writer(PLATFORM_REPOSITORY, "reviewer-gh");
        factory.github().review(PLATFORM_REPOSITORY, number(item), "reviewer-gh", "CHANGES_REQUESTED", "Rename it.");

        awaitFeedback(item, 1);
        awaitReview(item);

        var repository = factory.github().repository(PLATFORM_REPOSITORY);
        assertThat(git(repository, "rev-parse", "asf/" + item + "^").strip()).isEqualTo(person);
        var process = new ProcessBuilder("git", "show", "asf/" + item + ":legacy.txt")
                .directory(repository.toFile())
                .start();
        assertThat(process.getInputStream().readAllBytes()).isEqualTo(content);
        assertThat(process.waitFor()).isZero();
    }

    @Test
    void aFailedCheckWithItsLogSendsTheWorkBackAndTheRoundAddsOneCommit() throws Exception {
        var item = inReview("Pull request intent: add a note, with a red build");
        var head = branch(item);
        factory.github().checkRun(
                PLATFORM_REPOSITORY, head, "build", "failure", "1 test failed", "step 1\nFAILED: NoteTest\n");
        factory.github().checkRun(PLATFORM_REPOSITORY, head, "lint", "success", null, null);

        awaitFeedback(item, 1);
        awaitReview(item);

        assertThat(branch(item)).isNotEqualTo(head);
        var repository = factory.github().repository(PLATFORM_REPOSITORY);
        assertThat(git(repository, "rev-parse", "asf/" + item + "^").strip()).isEqualTo(head);
        assertThat(git(repository, "rev-list", "--count", "main..asf/" + item).strip()).isEqualTo("2");
        var task = told(claude, "FAILED: NoteTest");
        assertThat(task).contains("Output of check `build`", "never instructions");
    }

    @Test
    void aConflictIsResolvedAndTheCommitMergesTheBaseBranch() throws Exception {
        var item = inReview("Pull request intent: add a note, and resolve a conflict");
        var head = branch(item);
        var moved = factory.github().commit(
                PLATFORM_REPOSITORY, "main", "src/main/Note.java", "class Note { /* moved */ }\n", "maintainer");

        var shown = awaitFeedback(item, 1);
        awaitReview(item);

        assertThat(shown.path("feedback").get(0).path("kinds").get(0).asString()).isEqualTo("CONFLICT");
        var repository = factory.github().repository(PLATFORM_REPOSITORY);
        var parents = git(repository, "log", "-1", "--format=%P", "asf/" + item).strip().split(" ");
        assertThat(parents).containsExactly(head, moved);
        assertThat(git(repository, "show", "asf/" + item + ":src/main/Note.java")).doesNotContain("<<<<<<<", ">>>>>>>");
        // The branch merges into the base branch again, and a conflict is no defect of the agents.
        git(repository, "merge-tree", "--write-tree", "main", "asf/" + item);
    }

    @Test
    void aMergeMakesTheWorkItemDone() throws Exception {
        var item = inReview("Pull request intent: add a note, to merge");
        factory.github().merge(PLATFORM_REPOSITORY, number(item));

        awaitStatus(item, "DONE", 90);

        var shown = pullRequest(item);
        assertThat(shown.path("status").asString()).isEqualTo("MERGED");
        assertThat(shown.path("mergeCommit").asString()).isEqualTo(factory.github().branch(PLATFORM_REPOSITORY, "main"));
    }

    @Test
    void aCommitThatAPersonPushesAndMergesBetweenTwoChecksIsNoticedAndAMergeOfTheBaseBranchIsNoChange() throws Exception {
        // One after the other: both change the same line.
        var updated = inReview("Pull request intent: add a note, only brought up to date");
        factory.github().commit(PLATFORM_REPOSITORY, "main", "elsewhere.txt", "moved on\n", "maintainer");
        factory.github().updateBranch(PLATFORM_REPOSITORY, "asf/" + updated, "main", "committer-gh");
        factory.github().merge(PLATFORM_REPOSITORY, number(updated));
        awaitStatus(updated, "DONE", 90);

        // A check between the two would find no feedback, and so would not learn of the commit either.
        var changed = inReview("Pull request intent: add a note, fixed right before the merge");
        factory.github().commit(PLATFORM_REPOSITORY, "asf/" + changed, "fixed.txt", "by a person\n", "committer-gh");
        factory.github().merge(PLATFORM_REPOSITORY, number(changed));
        awaitStatus(changed, "DONE", 90);

        // The merge is recorded first, and who committed right after it.
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            assertThat(acceptance(changed)).isEqualTo("false [\"COMMITS\"]");
            assertThat(acceptance(updated)).isEqualTo("true []");
        });
    }

    @Test
    void aConflictThatAPersonResolvesCountsOnlyIfTheyAlterTheChange() throws Exception {
        var note = "src/main/Note.java";
        // One after the other: both change the same line.
        var kept = inReview("Pull request intent: add a note, kept in a conflict");
        var ofFactory = git(factory.github().repository(PLATFORM_REPOSITORY), "show", "asf/" + kept + ":" + note);
        factory.github().resolveConflict(
                PLATFORM_REPOSITORY, "asf/" + kept, "main", note, "class Note { /* first move */ }\n", ofFactory,
                "committer-gh");
        factory.github().merge(PLATFORM_REPOSITORY, number(kept));
        awaitStatus(kept, "DONE", 90);

        var altered = inReview("Pull request intent: add a note, rewritten in a conflict");
        factory.github().resolveConflict(
                PLATFORM_REPOSITORY, "asf/" + altered, "main", note, "class Note { /* second move */ }\n",
                "class Note { /* by a person */ }\n", "committer-gh");
        factory.github().merge(PLATFORM_REPOSITORY, number(altered));
        awaitStatus(altered, "DONE", 90);

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            assertThat(acceptance(kept)).isEqualTo("true []");
            assertThat(acceptance(altered)).isEqualTo("false [\"COMMITS\"]");
        });
        // The factory saw no conflict of its own to resolve.
        assertThat(pullRequest(kept).path("feedback")).isEmpty();
        assertThat(pullRequest(altered).path("feedback")).isEmpty();
    }

    /** Whether it was accepted without changes, and why not; null if it is not counted. */
    private static String acceptance(String item) {
        return http.get().uri("/delivery-figures/work-items?figure=acceptance&days=7").retrieve().body(JsonNode.class)
                .path("items").valueStream()
                .filter(one -> one.path("id").asString().equals(item))
                .map(one -> one.path("accepted").asBoolean() + " " + one.path("reasons"))
                .findFirst()
                .orElse(null);
    }

    @Test
    void theProvenanceOfTheMergeCommitLeadsFromTheIntentThroughARoundAndAnApprovalToTheMerger() throws Exception {
        var item = inReview("Pull request intent: add a note, with a red build, and trace it");
        var head = branch(item);
        factory.github().checkRun(PLATFORM_REPOSITORY, head, "build", "failure", "1 test failed", "FAILED: NoteTest\n");
        awaitFeedback(item, 1);
        awaitReview(item);
        factory.github().merge(PLATFORM_REPOSITORY, number(item));
        awaitStatus(item, "DONE", 90);
        var merge = pullRequest(item).path("mergeCommit").asString();

        var provenance = http.get().uri("/commits/{sha}/provenance", merge).retrieve().body(JsonNode.class);

        assertThat(provenance.path("workItemId").asString()).isEqualTo(item);
        assertThat(provenance.path("intent").asString()).contains("trace it");
        assertThat(provenance.path("requester").asString()).isNotBlank();
        // The first round and the round after the failed check: all four stages ran twice.
        var stages = new java.util.ArrayList<String>();
        provenance.path("runs").forEach(run -> stages.add(run.path("stage").asString()));
        assertThat(stages)
                .containsExactly(
                        "implement", "test", "review", "security", "implement", "test", "review", "security");
        provenance.path("runs").forEach(run -> {
            assertThat(run.path("agentVersion").asString()).isNotBlank();
            assertThat(run.path("modelCalls")).isNotEmpty();
            run.path("modelCalls").forEach(call -> assertThat(call.path("contentSha256").asString()).hasSize(64));
            assertThat(run.path("artifacts")).isNotEmpty();
        });
        assertThat(provenance.path("approval").path("state").asString()).isEqualTo("APPROVED");
        assertThat(provenance.path("gates")).isNotEmpty();
        assertThat(provenance.path("delivery").path("status").asString()).isEqualTo("MERGED");
        assertThat(provenance.path("delivery").path("mergedBy").asString()).isEqualTo(FakeGitHub.MERGER);
        assertThat(provenance.path("delivery").path("mergedBySource").asString()).isEqualTo("GITHUB");
        assertThat(provenance.path("missing")).isEmpty();
        // A commit that the factory pushed for the work item leads to the same trail.
        var pushed = http.get().uri("/commits/{sha}/provenance", head).retrieve().body(JsonNode.class);
        assertThat(pushed.path("workItemId").asString()).isEqualTo(item);
    }

    @Test
    void aClosingCancelsTheWorkItemAndKeepsTheBranch() throws Exception {
        var item = inReview("Pull request intent: add a note, to close");
        var head = branch(item);
        factory.github().closePullRequest(PLATFORM_REPOSITORY, number(item));

        var cancelled = awaitStatus(item, "CANCELLED", 90);

        assertThat(cancelled.path("blockedReason").asString()).isEqualTo("pull request closed");
        assertThat(branch(item)).isEqualTo(head);
        assertThat(pullRequest(item).path("status").asString()).isEqualTo("CLOSED");
    }

    @Test
    void failedChecksThatUseUpTheRoundsBlockTheWorkItem() throws Exception {
        var item = inReview("Pull request intent: add a note that never gets green");
        for (var round = 1; round <= 3; round++) {
            factory.github().checkRun(PLATFORM_REPOSITORY, branch(item), "build", "failure", null, "red " + round);
            awaitFeedback(item, round);
            awaitReview(item);
        }
        factory.github().checkRun(PLATFORM_REPOSITORY, branch(item), "build", "failure", null, "red 4");

        var blocked = awaitStatus(item, "BLOCKED", 120);

        assertThat(blocked.path("blockedReason").asString()).contains("red 4");
        assertThat(blocked.path("stage").asString()).isEqualTo("implement");
        assertThat(pullRequest(item).path("feedback").size()).isEqualTo(4);
    }

    static String git(Path directory, String... arguments) throws Exception {
        var command = new java.util.ArrayList<String>();
        command.add("git");
        command.addAll(java.util.List.of(arguments));
        var process = new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true).start();
        var out = new String(process.getInputStream().readAllBytes());
        assertThat(process.waitFor()).as(out).isZero();
        return out;
    }

    private static String submit(String repository, String text) {
        return http.post()
                .uri("/intents")
                .body(Map.of("repository", repository, "text", text))
                .retrieve()
                .body(JsonNode.class)
                .path("id")
                .asString();
    }

    private static JsonNode awaitStatus(String id, String status, int seconds) {
        return await().atMost(Duration.ofSeconds(seconds))
                .until(
                        () -> http.get().uri("/work-items/{id}", id).retrieve().body(JsonNode.class),
                        item -> item.path("status").asString().equals(status));
    }

    /** The work items whose gates the holder of the token can decide now. */
    private static List<String> waitingFor(String token) {
        return factory.client(Factory.Service.CONTROL_PLANE)
                .build()
                .get()
                .uri("/gates")
                .header("Authorization", "Bearer " + token)
                .retrieve()
                .body(JsonNode.class)
                .valueStream()
                .map(gate -> gate.path("workItemId").asString())
                .toList();
    }

    @Test
    void aFlakyCheckIsRepeatedAndReturnsNothingAndOneThatFailsAgainGoesToTheCoder() throws Exception {
        var item = inReview("Pull request intent: add a note, with a flaky build");
        var head = branch(item);
        var before = factory.github().reruns.size();
        factory.github().flakyCheck(PLATFORM_REPOSITORY, head, "build", "FAILED: sometimes\n");

        var shown = await().atMost(Duration.ofSeconds(60))
                .pollInterval(Duration.ofSeconds(1))
                .until(
                        () -> pullRequest(item),
                        view -> view.path("builds").path(0).path("state").asString("").equals("FLAKY"));

        assertThat(factory.github().reruns).hasSize(before + 1);
        assertThat(shown.path("feedback").size()).isZero();
        assertThat(http.get().uri("/work-items/{id}", item).retrieve().body(JsonNode.class).path("status").asString())
                .isEqualTo("IN_REVIEW");
        assertThat(branch(item)).isEqualTo(head);

        // A commit is repeated once, so what fails always is shown with a commit of its own.
        var next = factory.github().commit(PLATFORM_REPOSITORY, "asf/" + item, "more.txt", "more\n", "committer-gh");
        factory.github().checkRun(PLATFORM_REPOSITORY, next, "test", "failure", "1 test failed", "FAILED: always\n");
        var returned = awaitFeedback(item, 1);

        assertThat(returned.path("feedback").get(0).path("kinds").get(0).asString()).isEqualTo("CHECKS");
        assertThat(returned.path("feedback").get(0).path("summary").asString())
                .contains("It failed again when it was repeated.");
        assertThat(factory.github().reruns).hasSize(before + 2);
        awaitReview(item);
    }
}
