package dev.asf.channels.adapter.slack;

import static dev.asf.channels.adapter.slack.FakeSlack.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.channels.core.ChatFailure;
import dev.asf.channels.core.DecisionOpening;
import dev.asf.channels.core.application.decide.DecideCommand;
import dev.asf.channels.core.application.opendecision.OpenDecisionQuery;
import dev.asf.channels.core.domain.model.MessageContent;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.DomainCommand;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.albertsanso.commons.query.DomainQuery;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The adapter against a fake Slack on this machine, with the core behind the buses played by the test. */
class SlackAdapterTest {

    private static final UUID GATE = UUID.randomUUID();
    private static final String VALUE = GATE + " digest";

    private final FakeSlack slack = new FakeSlack();
    private final SlackApi api = new SlackApi(URI.create(slack.url()), FakeSlack.BOT_TOKEN, FakeSlack.APP_TOKEN);
    private final SlackChat chat = new SlackChat(api);
    private final List<DecideCommand> decisions = new CopyOnWriteArrayList<>();
    private final List<OpenDecisionQuery> openings = new CopyOnWriteArrayList<>();
    private final AtomicInteger woken = new AtomicInteger();
    private DomainCommandResponse outcome = DomainCommandResponse.successResponse(GATE);
    private List<String> roles = List.of("code-owner");
    private SocketMode socket;

    private final CommandBus commands = new CommandBus() {
        @Override
        public DomainCommandResponse push(DomainCommand command) {
            decisions.add((DecideCommand) command);
            return outcome;
        }

        @Override
        public void registerHandler(DomainCommandHandler handler) {
            throw new UnsupportedOperationException();
        }
    };

    private final QueryBus queries = new QueryBus() {
        @Override
        @SuppressWarnings("unchecked")
        public <R> DomainQueryResponse<R> push(DomainQuery query) {
            var opening = (OpenDecisionQuery) query;
            openings.add(opening);
            DecisionOpening answer = opening.account().equals("U-cora")
                    ? new DecisionOpening.Dialog(GATE, "Add <!channel>", 2, 2, "https://f.example/x", roles)
                    : new DecisionOpening.Refused("This account is not known to the factory.");
            return (DomainQueryResponse<R>) DomainQueryResponse.sucessResponse(answer);
        }

        @Override
        public void registerHandler(DomainQueryHandler<?, ?> handler) {
            throw new UnsupportedOperationException();
        }
    };

    private void connect() {
        socket = new SocketMode(api, new SlackInteractions(api, commands, queries, woken::incrementAndGet));
        socket.start();
        await(() -> socket.connected() ? true : null, "the connection");
    }

    @AfterEach
    void stop() {
        if (socket != null) {
            socket.close();
        }
        slack.close();
    }

    private static MessageContent content(String headline) {
        return new MessageContent(
                headline,
                "Fix <!channel> & <https://evil.example|this>",
                List.of("Repository: shop"),
                List.of(new MessageContent.Link("Open in the factory", "https://f.example/x")),
                new MessageContent.Decide(GATE, "digest"));
    }

    @Test
    void sendsADirectMessageWhoseTextMentionsNobody() {
        var ref = chat.post("U-cora", content("A change waits for your approval"));

        var message = slack.messages("U-cora").getFirst();
        assertEquals("DU-cora", ref.channel());
        assertEquals("A change waits for your approval", message.headline());
        assertEquals(VALUE, message.button(SlackBlocks.APPROVE));
        assertEquals(VALUE, message.button(SlackBlocks.CHANGES));
        var sent = slack.calls("chat.postMessage").getFirst().body();
        assertFalse(sent.path("unfurl_links").asBoolean(true));
        var escaped = "Fix &lt;!channel&gt; &amp; &lt;https://evil.example|this&gt;";
        assertEquals(escaped, message.blocks().path(1).path("text").path("text").asString(""));
        assertEquals("plain_text", message.blocks().path(1).path("text").path("type").asString(""));
        assertFalse(sent.toString().contains("<!channel>"));
    }

    @Test
    void offersNoApprovalForAGateThatNeedsSignaturesButStillChanges() {
        var content = content("A change waits for your approval");
        chat.post("U-cora", new MessageContent(
                content.headline(), content.title(), content.facts(), content.links(),
                new MessageContent.Decide(GATE, "digest", true)));

        var message = slack.messages("U-cora").getFirst();
        assertNull(message.button(SlackBlocks.APPROVE));
        assertEquals(VALUE, message.button(SlackBlocks.CHANGES));
    }

    @Test
    void changesAMessageInItsPlace() {
        var ref = chat.post("U-cora", content("A change waits for your approval"));

        chat.update(ref, new MessageContent("Approved by cora", "Fix", List.of(), List.of(), null));

        var message = slack.messages("U-cora").getFirst();
        assertEquals(1, slack.messages("U-cora").size());
        assertEquals("Approved by cora", message.headline());
        assertNull(message.button(SlackBlocks.APPROVE));
    }

    @Test
    void saysWhichFailuresARetryChangesAndHowLongToWait() {
        slack.refuse("chat.postMessage", "account_inactive");
        var gone = assertThrows(ChatFailure.class, () -> chat.post("U-cora", content("x")));
        assertTrue(gone.permanent());

        slack.rateLimit(30);
        var limited = assertThrows(ChatFailure.class, () -> chat.post("U-cora", content("x")));
        assertFalse(limited.permanent());
        assertEquals(Duration.ofSeconds(30), limited.retryAfter());

        slack.outage(true);
        var away = assertThrows(ChatFailure.class, () -> chat.post("U-cora", content("x")));
        assertFalse(away.permanent());
    }

    @Test
    void noFailureHoldsAToken() {
        var wrong = new SlackChat(new SlackApi(URI.create(slack.url()), "xoxb-secret", "xapp-secret"));

        var refused = assertThrows(ChatFailure.class, () -> wrong.post("U-cora", content("x")));

        assertFalse(refused.permanent());
        assertEquals(Duration.ofMinutes(5), refused.retryAfter());
        assertFalse(refused.getMessage().contains("secret"));
    }

    @Test
    void aButtonOpensADialogAndTheDialogDecides() {
        connect();

        var trigger = slack.press("U-cora", SlackBlocks.APPROVE, VALUE);
        var dialog = slack.openedView(trigger);
        assertTrue(dialog.toString().contains("Points that need attention: 2"));
        assertTrue(dialog.toString().contains("Add &lt;!channel&gt;"));
        assertTrue(decisions.isEmpty());

        var view = slack.submit("U-cora", trigger, null);
        assertEquals("Done. Your decision is recorded.", text(slack.updatedView(view)));
        var decision = decisions.getFirst();
        assertEquals("U-cora", decision.account());
        assertEquals(GATE, decision.gateId());
        assertEquals("digest", decision.digest());
        assertEquals("code-owner", decision.role());
        assertTrue(decision.approve());
        assertNull(decision.comment());
        await(() -> woken.get() == 1 ? true : null, "the sweep to be woken");
    }

    @Test
    void asksForACommentWithARequestForChangesAndSaysWhyItIsRefused() {
        outcome = DomainCommandResponse.failResponse("The gate is already decided or withdrawn");
        roles = List.of("code-owner", "security");
        connect();

        var trigger = slack.press("U-cora", SlackBlocks.CHANGES, VALUE);
        var dialog = slack.openedView(trigger);
        assertTrue(dialog.toString().contains("passes through Slack"));
        assertTrue(dialog.toString().contains("static_select"));
        var view = slack.submit("U-cora", trigger, "Check the token");

        assertEquals("The gate is already decided or withdrawn", text(slack.updatedView(view)));
        assertFalse(decisions.getFirst().approve());
        assertEquals("Check the token", decisions.getFirst().comment());
    }

    @Test
    void answersADialogAtOnceAndAgainWhenItArrivesTwice() {
        connect();
        var trigger = slack.press("U-cora", SlackBlocks.APPROVE, VALUE);
        var metadata = slack.openedView(trigger).path("private_metadata").asString("");
        var payload = Map.of(
                "type", "view_submission",
                "team", Map.of("id", FakeSlack.TEAM),
                "user", Map.of("id", "U-cora", "team_id", FakeSlack.TEAM),
                "view", Map.of("id", "V1", "callback_id", "decide", "private_metadata", metadata));

        slack.envelope("e1", payload);
        var first = slack.acknowledgement("e1");
        slack.updatedView("V1");
        slack.envelope("e1", payload);

        assertEquals("update", first.path("payload").path("response_action").asString(""));
        assertEquals("Being recorded…", text(first.path("payload").path("view")));
        // Nothing is kept about envelopes: the gate refuses the second decision.
        await(() -> decisions.size() == 2 ? true : null, "the second decision");
    }

    @Test
    void showsNothingToAnUnknownAccountAndToOneOfAnotherWorkspace() {
        connect();

        var unknown = slack.openedView(slack.press("U-nobody", SlackBlocks.APPROVE, VALUE));
        var elsewhere = slack.openedView(slack.press("U-cora", "T-other", SlackBlocks.APPROVE, VALUE));

        assertEquals("This account is not known to the factory.", text(unknown));
        assertEquals("This account is not known to the factory.", text(elsewhere));
        // The other workspace is refused before the factory is asked.
        assertEquals(List.of("U-nobody"), openings.stream().map(OpenDecisionQuery::account).toList());
        assertTrue(decisions.isEmpty());
    }

    @Test
    void connectsAgainWhenAskedAndWhenTheConnectionBreaks() {
        connect();

        slack.askToReconnect();
        await(() -> slack.calls("apps.connections.open").size() == 2 ? true : null, "a new connection");
        await(() -> socket.connected() ? true : null, "the connection");

        slack.drop();
        await(() -> slack.calls("apps.connections.open").size() == 3 ? true : null, "another connection");
        await(() -> socket.connected() ? true : null, "the connection");
        assertNotNull(slack.openedView(slack.press("U-cora", SlackBlocks.APPROVE, VALUE)));
    }

    @Test
    void keepsTryingWhileSlackDoesNotAnswerAndStartsAllTheSame() {
        slack.outage(true);
        socket = new SocketMode(api, new SlackInteractions(api, commands, queries, woken::incrementAndGet));
        socket.start();
        assertFalse(socket.connected());

        slack.outage(false);

        await(() -> socket.connected() ? true : null, "the connection");
    }

    private static String text(tools.jackson.databind.JsonNode view) {
        return view.path("blocks").path(0).path("text").path("text").asString("");
    }
}
