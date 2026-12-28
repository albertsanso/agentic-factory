package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.asf.channels.adapter.slack.FakeSlack;
import dev.asf.e2e.Factory.Service;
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

/**
 * People are told in Slack, played by {@link FakeSlack}, and decide there. The workflow is the shipped one, which asks
 * the requester about a specification and others about the change.
 */
class NotificationsIT {

    private static final String REQUESTER = Factory.REQUESTER_ACCOUNT;
    private static final String OPERATOR = Factory.OPERATOR_ACCOUNT;
    private static final String CODE_OWNER = Factory.CODE_OWNER_ACCOUNT;
    private static final String COMMITTER = Factory.COMMITTER_ACCOUNT;
    private static final String REPOSITORY = "acme/pr";

    private static final String APPROVAL = "A change waits for your approval";
    private static final String OF_SPECIFICATION = "A specification waits for your approval";

    private static FakeClaude claude;
    private static FakeSlack slack;
    private static Factory factory;

    @TempDir
    static Path directory;

    private static RestClient requester;

    @BeforeAll
    static void startFactory() throws Exception {
        claude = new FakeClaude();
        slack = new FakeSlack();
        factory = new Factory(claude.url(), directory, Factory::writeReadme, "test-key", Map.of(
                        Service.CONTROL_PLANE, Map.of("ASF_WORKFLOWS_DIR", Factory.shippedWorkflows().toString())))
                .slack(slack);
        factory.start();
        requester = factory.client(Service.CONTROL_PLANE)
                .defaultHeaders(headers -> headers.setBearerAuth(factory.requesterToken()))
                .build();
    }

    @AfterAll
    static void stopFactory() {
        if (factory != null) {
            factory.close();
        }
        if (slack != null) {
            slack.close();
        }
        if (claude != null) {
            claude.close();
        }
    }

    @Test
    void aSpecificationAndItsChangeAreApprovedInChat() {
        var item = submit("demo", "Greet people, specified in two versions, approved in chat");

        var specification = awaitMessage(REQUESTER, item, OF_SPECIFICATION);
        assertThat(about(OPERATOR, item)).isEmpty();
        assertThat(about(CODE_OWNER, item)).isEmpty();
        assertThat(specification.button("approve")).isNotNull();
        decideInChat(REQUESTER, specification, "approve", null);
        awaitHeadline(REQUESTER, item, "Approved by e2e-requester");

        // Both code owners are told about the change, and the requester is not.
        var change = awaitMessage(CODE_OWNER, item, APPROVAL);
        awaitMessage(COMMITTER, item, APPROVAL);
        assertThat(about(REQUESTER, item)).noneMatch(m -> m.headline().equals(APPROVAL));
        var confirmation = openInChat(CODE_OWNER, change, "approve");
        assertThat(confirmation.view().toString()).contains("Risk tier: ", "Points that need attention: ", item);
        assertThat(gates(item).get(0).path("status").asString()).isEqualTo("OPEN");
        submitInChat(CODE_OWNER, confirmation, null);

        awaitHeadline(CODE_OWNER, item, "Approved by e2e-code-owner");
        awaitHeadline(COMMITTER, item, "Approved by e2e-code-owner");
        assertThat(about(COMMITTER, item)).allSatisfy(m -> assertThat(m.button("approve")).isNull());
        var decision = gates(item).get(0).path("decisions").get(0);
        assertThat(decision.path("approver").asString()).isEqualTo("e2e-code-owner");
        awaitStatus(item, "DONE");
        awaitMessage(REQUESTER, item, "Your work is done");
    }

    @Test
    void changesAreRequestedInChatAndStrangersDecideNothing() {
        var text = "Greet people, specified in two versions, changes asked in chat";
        var item = submit("demo", text);
        approveSpecification(item);
        var change = awaitMessage(CODE_OWNER, item, APPROVAL);
        var value = change.button("approve");

        var unknown = slack.openedView(slack.press("U0STRANGER", "approve", value));
        var elsewhere = slack.openedView(slack.press(CODE_OWNER, "T0OTHER", "approve", value));
        // Known, and no approver of this change: the requester.
        var own = slack.openedView(slack.press(REQUESTER, "approve", value));
        assertThat(unknown.toString()).contains("not known to the factory").doesNotContain(item);
        assertThat(elsewhere.toString()).contains("not known to the factory").doesNotContain(item);
        assertThat(own.toString()).contains("nothing here for you to decide").doesNotContain(item);
        assertThat(gates(item).get(0).path("status").asString()).isEqualTo("OPEN");

        decideInChat(CODE_OWNER, change, "changes", "Say hello to everybody by name");

        awaitHeadline(CODE_OWNER, item, "e2e-code-owner asked for changes");
        await().atMost(Duration.ofSeconds(120))
                .until(() -> asked("Coder", text).stream()
                        .anyMatch(task -> task.contains("Say hello to everybody by name")));
        assertThat(sent()).doesNotContain("Say hello to everybody by name");
        cancel(item);
    }

    @Test
    void theRequesterOfBlockedWorkIsToldWithoutTheQuestion() {
        var item = submit("demo", "Unclear intent: be nicer to people, told in chat");

        var blocked = awaitMessage(REQUESTER, item, "Your work is blocked");

        assertThat(blocked.blocks().toString()).contains("Stage: specify").doesNotContain("Whom do we greet?");
        assertThat(sent()).doesNotContain("Whom do we greet?");
        cancel(item);
        awaitHeadline(REQUESTER, item, "No action is needed any more");
        // The requester cancelled it themselves.
        assertThat(about(REQUESTER, item)).hasSize(1);
    }

    @Test
    void anOpenGateIsRemindedOfAndThenTheOperatorsAreTold() {
        var item = submit("demo", "Greet people, specified in two versions, left waiting");
        awaitMessage(REQUESTER, item, OF_SPECIFICATION);

        var reminder = await().atMost(Duration.ofSeconds(100))
                .until(() -> find(REQUESTER, item, "Reminder: a specification still waits for your approval"),
                        m -> m != null);
        assertThat(reminder.button("approve")).isNotNull();
        assertThat(about(OPERATOR, item)).isEmpty();

        var told = await().atMost(Duration.ofSeconds(100))
                .until(() -> find(OPERATOR, item, "A specification is waiting for somebody else to approve it"),
                        m -> m != null);
        assertThat(told.button("approve")).isNull();
        assertThat(about(REQUESTER, item)).hasSize(2);
        cancel(item);
        // Every message about the gate says that nothing is needed.
        awaitHeadline(OPERATOR, item, "No decision is needed any more");
        await().atMost(Duration.ofSeconds(60))
                .until(() -> about(REQUESTER, item).stream().allMatch(m -> m.button("approve") == null));
    }

    @Test
    void aRoundOfReworkDoesNotAnnounceThePullRequestAgain() throws Exception {
        var item = submit("pr", "Pull request intent: add a note, told in chat");
        approveSpecification(item);
        awaitReview(item);
        var opened = awaitMessage(REQUESTER, item, "A pull request is open for your work");
        assertThat(opened.blocks().toString()).contains("/pull/");

        var number = factory.github().pullRequests(REPOSITORY).stream()
                .filter(pull -> pull.head().equals("asf/" + item))
                .findFirst()
                .orElseThrow()
                .number();
        factory.github().writer(REPOSITORY, "reviewer-gh");
        factory.github().review(REPOSITORY, number, "reviewer-gh", "CHANGES_REQUESTED", "Please rename the class.");
        await().atMost(Duration.ofSeconds(120))
                .pollInterval(Duration.ofSeconds(1))
                .until(() -> !workItem(item).path("status").asString().equals("IN_REVIEW"));
        awaitReview(item);
        // Longer than the sweep takes to send a second announcement, if there were one.
        Thread.sleep(Duration.ofSeconds(8));

        assertThat(about(REQUESTER, item))
                .filteredOn(m -> m.headline().equals("A pull request is open for your work"))
                .hasSize(1);
        cancel(item);
    }

    @Test
    void anOutageSendsNothingAboutWhatWasDecidedMeanwhileAndARestartSendsNothingTwice() throws Exception {
        var before = submit("demo", "Greet people, specified in two versions, before the restart");
        awaitMessage(REQUESTER, before, OF_SPECIFICATION);

        slack.outage(true);
        var during = submit("demo", "Greet people, specified in two versions, during the outage");
        approveSpecification(during);
        // The work goes on: its change waits at a gate, which is decided over the API.
        await().atMost(Duration.ofSeconds(180)).until(() -> isOpen(during, "CHANGE"));
        assertThat(factory.approve(during)).isTrue();
        awaitStatus(during, "DONE");
        slack.outage(false);

        awaitMessage(REQUESTER, during, "Your work is done");
        assertThat(about(CODE_OWNER, during)).isEmpty();
        assertThat(about(REQUESTER, during)).noneMatch(m -> m.headline().equals(OF_SPECIFICATION));

        var sent = about(REQUESTER, before).size();
        factory.restart(Service.CONTROL_PLANE);
        await().atMost(Duration.ofSeconds(60)).until(() -> slack.connections() > 0);
        Thread.sleep(Duration.ofSeconds(8));
        // A reminder may have come meanwhile; the first message is never sent again.
        assertThat(about(REQUESTER, before))
                .filteredOn(m -> m.headline().equals(OF_SPECIFICATION))
                .hasSize(1);
        assertThat(about(REQUESTER, before)).hasSizeBetween(sent, sent + 1);
        cancel(before);
    }

    /** Over everything that this factory sends, whatever test made it send it. */
    @Test
    void whatIsSentHoldsNoQuestionNoFileContentAndNoToken() {
        var text = "Greet people, specified in two versions, searched afterwards";
        var item = submit("demo", text);
        approveSpecification(item);
        awaitMessage(CODE_OWNER, item, APPROVAL);
        var unclear = submit("demo", "Unclear intent: searched afterwards");
        awaitMessage(REQUESTER, unclear, "Your work is blocked");
        var patch = factory.api().get().uri("/work-items/{id}/changes", item).retrieve().body(String.class);
        var added = patch.lines()
                .filter(line -> line.startsWith("+") && !line.startsWith("+++") && line.length() > 12)
                .map(line -> line.substring(1).strip())
                .toList();
        assertThat(added).isNotEmpty();

        var sent = sent();
        assertThat(sent)
                .contains(item)
                .doesNotContain("Whom do we greet?", "First draft", "Second draft", "greet.sh")
                .doesNotContain(FakeSlack.BOT_TOKEN, FakeSlack.APP_TOKEN, "asf_")
                .doesNotContain(factory.operatorToken(), factory.requesterToken());
        added.forEach(line -> assertThat(sent).doesNotContain(line));
        cancel(item);
        cancel(unclear);
    }

    // ------------------------------------------------------------------------------------------------ helpers

    /** Everything that Slack took. */
    private static String sent() {
        return slack.calls().stream().map(call -> call.body().toString()).reduce("", String::concat);
    }

    private static List<FakeSlack.Message> about(String account, String item) {
        return slack.messages(account).stream()
                .filter(message -> message.blocks().toString().contains(item))
                .toList();
    }

    private static FakeSlack.Message find(String account, String item, String headline) {
        return about(account, item).stream()
                .filter(message -> message.headline().equals(headline))
                .findFirst()
                .orElse(null);
    }

    private static FakeSlack.Message awaitMessage(String account, String item, String headline) {
        return await("\"" + headline + "\" to " + account)
                .atMost(Duration.ofSeconds(180))
                .until(() -> find(account, item, headline), message -> message != null);
    }

    /** As {@link #awaitMessage}, for a message that was changed to say this. */
    private static void awaitHeadline(String account, String item, String headline) {
        awaitMessage(account, item, headline);
    }

    /** A dialog that a button opened, and the trigger by which it is submitted. */
    private record Dialog(String trigger, JsonNode view) {}

    private static Dialog openInChat(String account, FakeSlack.Message message, String action) {
        var trigger = slack.press(account, action, message.button(action));
        return new Dialog(trigger, slack.openedView(trigger));
    }

    private static void submitInChat(String account, Dialog dialog, String comment) {
        var outcome = slack.updatedView(slack.submit(account, dialog.trigger(), comment));
        assertThat(outcome.toString()).contains("Your decision is recorded");
    }

    private static void decideInChat(String account, FakeSlack.Message message, String action, String comment) {
        submitInChat(account, openInChat(account, message, action), comment);
    }

    private static String submit(String repository, String text) {
        return requester.post()
                .uri("/intents")
                .body(Map.of("repository", repository, "text", text))
                .retrieve()
                .body(JsonNode.class)
                .path("id")
                .asString();
    }

    private static void cancel(String item) {
        requester.post().uri("/work-items/{id}/cancel", item).retrieve().toBodilessEntity();
    }

    private static JsonNode workItem(String item) {
        return factory.api().get().uri("/work-items/{id}", item).retrieve().body(JsonNode.class);
    }

    private static JsonNode gates(String item) {
        return factory.api().get().uri("/work-items/{id}/gates", item).retrieve().body(JsonNode.class);
    }

    private static boolean isOpen(String item, String subject) {
        var gate = gates(item).get(0);
        return gate != null
                && gate.path("status").asString().equals("OPEN")
                && gate.path("subject").asString().equals(subject);
    }

    /** Over the API, as the requester. */
    private static void approveSpecification(String item) {
        await().atMost(Duration.ofSeconds(180)).until(() -> isOpen(item, "SPECIFICATION"));
        var gate = gates(item).get(0);
        requester.post()
                .uri("/gates/{id}/approve", gate.path("id").asString())
                .body(Map.of("role", "requester", "change", gate.path("change").asString()))
                .retrieve()
                .toBodilessEntity();
    }

    private static void awaitReview(String item) {
        await().atMost(Duration.ofSeconds(180)).pollInterval(Duration.ofSeconds(1)).until(() -> {
            if (isOpen(item, "CHANGE")) {
                factory.approve(item);
            }
            return workItem(item).path("status").asString().equals("IN_REVIEW");
        });
    }

    private static void awaitStatus(String item, String status) {
        await().atMost(Duration.ofSeconds(180))
                .until(() -> workItem(item).path("status").asString().equals(status));
    }

    private static List<String> asked(String agent, String text) {
        return claude.requests.stream()
                .filter(request -> request.path("system").asString().contains("You are the " + agent + " agent"))
                .map(request -> request.path("messages").path(0).toString())
                .filter(task -> task.contains(text))
                .toList();
    }
}
