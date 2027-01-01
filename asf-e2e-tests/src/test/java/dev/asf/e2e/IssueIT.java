package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/** Work from the issues of a repository on {@link FakeGitHub}. Only Claude and GitHub are fake. */
class IssueIT {

    private static final String REPOSITORY = "acme/pr";
    private static final FakeIssues.Account REQUESTER = new FakeIssues.Account("requester-gh", 1001);
    private static final FakeIssues.Account STRANGER = new FakeIssues.Account("stranger-gh", 1002);
    private static final Pattern WORK_ITEM = Pattern.compile("/portal/work-items/([0-9a-f-]{36})");
    private static final AtomicInteger NUMBERS = new AtomicInteger(100);

    private static FakeClaude claude;
    private static Factory factory;
    private static RestClient requester;

    /** The work that a test started and that is cancelled after it, so that it takes no room from the next. */
    private final List<String> started = new ArrayList<>();

    @TempDir
    static Path repositories;

    @BeforeAll
    static void startFactory() throws Exception {
        claude = new FakeClaude();
        // With the shipped workflows, in which the requester approves a specification first.
        factory = new Factory(claude.url(), repositories, Factory::writeReadme, "test-key", Map.of(
                        Factory.Service.CONTROL_PLANE,
                        Map.of("ASF_WORKFLOWS_DIR", Factory.shippedWorkflows().toString())))
                .issues();
        factory.start();
        requester = factory.client(Factory.Service.CONTROL_PLANE)
                .defaultHeader("Authorization", "Bearer " + factory.requesterToken())
                .build();
        // Labels count from the first look on.
        await().atMost(Duration.ofSeconds(60)).until(() -> issues().lists() > 0);
    }

    @AfterAll
    static void stopFactory() {
        if (factory != null) {
            factory.close();
        }
        if (claude != null) {
            claude.close();
        }
    }

    @AfterEach
    void cancelWhatIsLeft() {
        for (var item : started) {
            requester.post().uri("/work-items/{id}/cancel", item).exchange((_, _) -> null);
        }
    }

    private static FakeIssues issues() {
        return factory.github().issues;
    }

    private static int open(String title, String body) {
        var number = NUMBERS.incrementAndGet();
        issues().open(REPOSITORY, number, title, body);
        return number;
    }

    private static int labelled(String title) {
        var number = open(title, "Please.");
        issues().label(REPOSITORY, number, "factory", REQUESTER);
        return number;
    }

    private static List<String> comments(int issue) {
        return issues().own(REPOSITORY, issue);
    }

    private static List<String> awaitComments(int issue, String holding) {
        return await().atMost(Duration.ofSeconds(180))
                .until(() -> comments(issue), found -> found.stream().anyMatch(body -> body.contains(holding)));
    }

    /** The work item that the comments of the issue link to. */
    private String workItem(int issue) {
        var item = await().atMost(Duration.ofSeconds(60))
                .until(
                        () -> comments(issue).stream()
                                .map(WORK_ITEM::matcher)
                                .filter(java.util.regex.Matcher::find)
                                .map(match -> match.group(1))
                                .findFirst()
                                .orElse(null),
                        java.util.Objects::nonNull);
        if (!started.contains(item)) {
            started.add(item);
        }
        return item;
    }

    private static JsonNode shown(String item) {
        return requester.get().uri("/work-items/{id}", item).retrieve().body(JsonNode.class);
    }

    private static void approveSpecification(String item) {
        var gate = await().atMost(Duration.ofSeconds(180))
                .until(
                        () -> requester.get().uri("/work-items/{id}/gates", item).retrieve().body(JsonNode.class).get(0),
                        found -> found != null && found.path("status").asString().equals("OPEN"));
        var body = new HashMap<String, String>();
        body.put("role", gate.path("missingRoles").get(0).asString());
        body.put("change", gate.path("change").asString());
        requester.post()
                .uri("/gates/{id}/approve", gate.path("id").asString())
                .body(body)
                .retrieve()
                .toBodilessEntity();
    }

    private static void awaitStatus(String item, String status) {
        await().atMost(Duration.ofSeconds(180))
                .pollInterval(Duration.ofSeconds(1))
                .until(() -> {
                    var current = shown(item).path("status").asString();
                    if (current.equals("AWAITING_APPROVAL") && status.equals("IN_REVIEW")) {
                        factory.approve(item);
                    }
                    return current.equals(status);
                });
    }

    @Test
    void aLabelLeadsToAMergedPullRequestThatClosesTheIssue() throws Exception {
        var issue = labelled("Documentation intent: explain the greeting, from an issue");

        var item = workItem(issue);
        assertThat(shown(item).path("requester").asString()).isEqualTo("e2e-requester");
        assertThat(shown(item).path("issue").path("number").asInt()).isEqualTo(issue);
        awaitComments(issue, "specification of this work waits");
        approveSpecification(item);
        awaitStatus(item, "IN_REVIEW");
        awaitComments(issue, "The pull request of this work is open");

        var pull = factory.github().pullRequests(REPOSITORY).stream()
                .filter(candidate -> candidate.head().equals("asf/" + item))
                .findFirst()
                .orElseThrow();
        assertThat(pull.body()).startsWith("Closes " + REPOSITORY + "#" + issue + "\n");
        factory.github().merge(REPOSITORY, pull.number());

        awaitComments(issue, "the change was merged");
        assertThat(comments(issue)).hasSize(3);
    }

    @Test
    void aQuestionIsAnsweredInTheIssue() {
        var issue = labelled("Unclear intent: be nicer, from an issue");
        var item = workItem(issue);
        awaitComments(issue, "Your next comment in this issue is the answer");

        issues().comment(REPOSITORY, issue, STRANGER, "Not me to say");
        issues().comment(REPOSITORY, issue, REQUESTER, "Everybody, in English");

        awaitComments(issue, "This question was answered.");
        awaitComments(issue, "specification of this work waits");
        assertThat(shown(item).path("clarifications").get(0).path("answer").asString())
                .isEqualTo("Everybody, in English");
    }

    @Test
    void aStrangerWhoSetsTheLabelIsToldOnceAndNothingStarts() throws InterruptedException {
        var issue = open("Documentation intent: from a stranger", "Please.");
        issues().label(REPOSITORY, issue, "factory", STRANGER);

        awaitComments(issue, "may not start work here");
        // Two more looks at the issues.
        var looks = issues().lists();
        await().atMost(Duration.ofSeconds(30)).until(() -> issues().lists() >= looks + 2);

        assertThat(comments(issue)).hasSize(1);
        assertThat(comments(issue).getFirst()).doesNotContain("work-items");
    }

    @Test
    void anEditAfterTheLabelStartsNothing() {
        var issue = open("Documentation intent: edited after the label", "Please.");
        issues().labelAndEdit(REPOSITORY, issue, "factory", REQUESTER, "Something else entirely");

        awaitComments(issue, "was changed after the label was set");

        assertThat(comments(issue)).hasSize(1);
    }

    @Test
    void moreIssuesThanTheLimitWaitTheirTurn() {
        var first = labelled("Documentation intent: first of many");
        var second = labelled("Documentation intent: second of many");
        var third = labelled("Documentation intent: third of many");
        var item = workItem(first);
        workItem(second);

        awaitComments(third, "waits until other work");
        requester.post().uri("/work-items/{id}/cancel", item).retrieve().toBodilessEntity();

        workItem(third);
        awaitComments(first, "was cancelled");
    }

    @Test
    void aStopAfterPostingAndAnOutagePostNothingTwiceAndShowThePresentState() throws Exception {
        issues().holdReached = new CountDownLatch(1);
        issues().holdRelease = new CountDownLatch(1);
        var issue = labelled("Documentation intent: the factory stops while it comments");
        assertThat(issues().holdReached.await(90, TimeUnit.SECONDS)).isTrue();

        // The comment is there, and the factory has not noted it.
        factory.kill(Factory.Service.CONTROL_PLANE);
        issues().holdRelease.countDown();
        issues().holdRelease = null;
        factory.start(Factory.Service.CONTROL_PLANE);
        var item = workItem(issue);
        awaitComments(issue, "specification of this work waits");
        assertThat(comments(issue).stream().filter(body -> body.startsWith("**Factory:**"))).hasSize(1);

        issues().failing = true;
        try {
            requester.post().uri("/work-items/{id}/cancel", item).retrieve().toBodilessEntity();
        } finally {
            var looks = issues().lists();
            await().atMost(Duration.ofSeconds(60)).until(() -> issues().lists() > looks);
            issues().failing = false;
        }

        // Delays grow while GitHub fails: a new comment can be there before the change of an earlier one is retried.
        awaitComments(issue, "was cancelled. This issue");
        awaitComments(issue, "the work was cancelled");
        assertThat(comments(issue).stream().filter(body -> body.startsWith("**Factory:**")))
                .singleElement()
                .satisfies(body -> assertThat(body).contains("the work was cancelled"));
        assertThat(comments(issue).stream().filter(body -> body.contains("was cancelled. This issue"))).hasSize(1);
    }
}
