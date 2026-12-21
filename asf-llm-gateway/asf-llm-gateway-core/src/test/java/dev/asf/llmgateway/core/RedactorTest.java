package dev.asf.llmgateway.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.api.ModelCallUsage.Redaction;
import dev.asf.llmgateway.core.domain.model.Message;
import dev.asf.llmgateway.core.domain.model.ModelRequest;
import dev.asf.llmgateway.core.domain.model.RequestedTool;
import dev.asf.llmgateway.core.domain.model.ToolReply;
import dev.asf.platform.kernel.RunId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Secrets here are invented and assembled, so that no scanner reports this repository. */
class RedactorTest {

    private static final RunId RUN = new RunId(new UUID(0, 1));
    private static final RunId OTHER = new RunId(new UUID(0, 2));
    private static final String KEY = "AKIA" + "IOSFODNN7EXAMPLQ";
    private static final String TOKEN = "ghp_" + "Ab3dEf6hIj9lMn2pQr5tUv8xYz1BcD4fGh7J";

    private final Redactor redactor = new Redactor(Set.of());

    private static Message user(String text) {
        return new Message(text, null, null);
    }

    private static Message assistant(String turn) {
        return new Message(null, turn, null);
    }

    private static Message tool(String callId, String text) {
        return new Message(null, null, List.of(new ToolReply(callId, text, false)));
    }

    private static ModelRequest request(RunId run, String system, Message... conversation) {
        return new ModelRequest(run, system, List.of(conversation), List.of(), Map.of());
    }

    private static String text(Message message) {
        return message.user() != null
                ? message.user()
                : message.assistant() != null ? message.assistant() : message.toolOutputs().getFirst().text();
    }

    @Test
    void replacesASecretWithAPlaceholderThatNamesItsKind() {
        var out = redactor.redact(request(RUN, "sys", user("task"), tool("c1", "key=" + KEY + "\n")));

        var sent = text(out.request().conversation().getLast());
        assertTrue(sent.matches("key=\\[redacted:aws-access-key:[0-9a-f]{8}-1]\n"), sent);
        assertFalse(sent.contains(KEY));
        assertEquals(List.of(new Redaction("c1", "aws-access-key")), out.redactions());
    }

    @Test
    void aValueSeenTwiceHasOnePlaceholder() {
        var out = redactor.redact(
                request(RUN, "sys", user("task"), tool("c1", KEY), assistant("{}"), tool("c2", "again " + KEY)));

        var first = text(out.request().conversation().get(1));
        var second = text(out.request().conversation().get(3));
        assertEquals("again " + first, second);
    }

    @Test
    void aValueRecognisedLateLeavesEarlierTurnsAlone() {
        var plain = "sk-" + "Ab3dEf6hIj9lMn2pQr5tUv8xYz1BcD4fGh7J";
        // First it is only text; the later turn shows what it is.
        var out = redactor.redact(request(
                RUN,
                "sys",
                user("task"),
                tool("c1", "value " + plain.substring(3)),
                tool("c2", "key " + plain)));

        assertEquals("value " + plain.substring(3), text(out.request().conversation().get(1)));
        assertFalse(text(out.request().conversation().get(2)).contains(plain));
    }

    @Test
    void anEarlierValueIsReplacedFromTheTurnThatRevealsIt() {
        var secret = "Ab3dEf6hIj9lMn2pQr5tUv8x";
        var out = redactor.redact(request(
                RUN,
                "sys",
                tool("c1", "x " + secret),
                tool("c2", "password=" + secret),
                tool("c3", "again " + secret)));

        assertEquals("x " + secret, text(out.request().conversation().get(0)));
        assertFalse(text(out.request().conversation().get(1)).contains(secret));
        assertFalse(text(out.request().conversation().get(2)).contains(secret));
    }

    @Test
    void answersOfTheModelAreNotTouched() {
        var answer = "{\"text\":\"" + KEY + "\"}";

        var out = redactor.redact(request(RUN, "sys", user("task"), assistant(answer)));

        assertEquals(answer, text(out.request().conversation().getLast()));
        assertEquals(List.of(), out.redactions());
    }

    @Test
    void theSystemPromptAndTheTaskAreRedactedAsPrompt() {
        var out = redactor.redact(request(RUN, "use " + KEY, user("with " + TOKEN)));

        assertFalse(out.request().system().contains(KEY));
        assertFalse(text(out.request().conversation().getFirst()).contains(TOKEN));
        assertEquals(
                List.of(new Redaction("prompt", "aws-access-key"), new Redaction("prompt", "github-token")),
                out.redactions());
    }

    @Test
    void twoRunsHaveDifferentPlaceholders() {
        var one = redactor.redact(request(RUN, "sys", tool("c", KEY)));
        var two = redactor.redact(request(OTHER, "sys", tool("c", KEY)));

        assertFalse(text(one.request().conversation().getFirst()).equals(text(two.request().conversation().getFirst())));
    }

    @Test
    void onlyTheNewTurnsAreReported() {
        var out = redactor.redact(request(
                RUN, "sys", user("task"), tool("c1", KEY), assistant("{}"), tool("c2", "ok"), assistant("{}"),
                tool("c3", "x " + KEY + " " + TOKEN)));

        assertEquals(
                List.of(new Redaction("c3", "aws-access-key"), new Redaction("c3", "github-token")),
                out.redactions());
    }

    @Test
    void theSameTurnsAreReportedAgainAfterATruncatedAnswer() {
        var conversation = request(RUN, "sys", user("task"), assistant("{}"), tool("c1", KEY));

        assertEquals(redactor.redact(conversation).redactions(), redactor.redact(conversation).redactions());
        assertEquals(List.of(new Redaction("c1", "aws-access-key")), redactor.redact(conversation).redactions());
    }

    @Test
    void theRedactedFormOfEveryPrefixIsAPrefixOfTheWhole() {
        var turns = new ArrayList<Message>();
        turns.add(user("task with " + TOKEN));
        for (int i = 0; i < 12; i++) {
            turns.add(assistant("{\"n\":" + i + "}"));
            turns.add(tool("c" + i, i % 3 == 0 ? "secret=Zq8Zq8Zq8Zq" + i + " " + KEY : "plain " + i + " " + TOKEN));
        }
        var whole = redactor.redact(new ModelRequest(RUN, "sys " + KEY, turns, List.of(), Map.of()));
        for (int size = 0; size <= turns.size(); size++) {
            var prefix = redactor.redact(new ModelRequest(RUN, "sys " + KEY, turns.subList(0, size), List.of(), Map.of()));
            assertEquals(prefix.request().system(), whole.request().system());
            assertEquals(prefix.request().conversation(), whole.request().conversation().subList(0, size));
        }
    }

    @Test
    void doesNotRedactAPlaceholderAgain() {
        var first = redactor.redact(request(RUN, "sys", tool("c1", "password=hunter2hunter2")));
        var placeholder = text(first.request().conversation().getFirst()).substring("password=".length());

        var second = redactor.redact(request(RUN, "sys", tool("c1", "password=" + placeholder)));

        assertEquals("password=" + placeholder, text(second.request().conversation().getFirst()));
    }

    @Test
    void restoresTheValuesInNestedArguments() {
        var out = redactor.redact(request(RUN, "sys", tool("c1", "a " + KEY + " b " + TOKEN)));
        var sent = text(out.request().conversation().getFirst());
        var keyPlaceholder = sent.substring(2, sent.indexOf(" b"));
        var tokenPlaceholder = sent.substring(sent.indexOf(" b ") + 3);
        var call = new RequestedTool(
                "t1",
                "edit_file",
                Map.of(
                        "path", "f",
                        "old_text", "k=" + keyPlaceholder,
                        "nested", Map.of("list", List.of("x", tokenPlaceholder, Map.of("deep", keyPlaceholder))),
                        "count", 3));

        var restored = out.mapping().restore(call);

        assertEquals("k=" + KEY, restored.arguments().get("old_text"));
        assertEquals(
                Map.of("list", List.of("x", TOKEN, Map.of("deep", KEY))), restored.arguments().get("nested"));
        assertEquals(3, restored.arguments().get("count"));
        assertEquals("t1", restored.id());
    }

    @Test
    void unknownPlaceholdersAndThoseOfAnotherRunStay() {
        var other = redactor.redact(request(OTHER, "sys", tool("c1", KEY)));
        var foreign = text(other.request().conversation().getFirst());
        var mine = redactor.redact(request(RUN, "sys", tool("c1", TOKEN)));
        var unknown = "[redacted:email:" + "0".repeat(8) + "-7]";

        var restored = mine.mapping().restore(new RequestedTool("t", "x", Map.of("a", foreign + " " + unknown)));

        assertEquals(foreign + " " + unknown, restored.arguments().get("a"));
    }

    @Test
    void redactingARestoredTextGivesTheSamePlaceholderAgain() {
        var out = redactor.redact(request(RUN, "sys", tool("c1", "key " + KEY)));
        var sent = text(out.request().conversation().getFirst());

        var restored = out.mapping().restore(sent);
        var again = redactor.redact(request(RUN, "sys", tool("c1", "key " + KEY), assistant("{}"), tool("c2", restored)));

        assertEquals("key " + KEY, restored);
        assertEquals(sent, text(again.request().conversation().get(2)));
    }

    @Test
    void personalDataOnlyWhenSwitchedOn() {
        var conversation = request(RUN, "sys", tool("c1", "write to jane@example.org"));

        assertEquals(
                "write to jane@example.org", text(redactor.redact(conversation).request().conversation().getFirst()));
        var on = new Redactor(Set.of("email")).redact(conversation);
        assertFalse(text(on.request().conversation().getFirst()).contains("jane@"));
        assertEquals(List.of(new Redaction("c1", "email")), on.redactions());
    }

    @Test
    void aLargeConversationIsFast() {
        var turns = new ArrayList<Message>();
        for (int i = 0; i < 200; i++) {
            turns.add(assistant("{}"));
            turns.add(tool("c" + i, ("line " + i + " lorem ipsum dolor ").repeat(500) + KEY));
        }
        var started = System.nanoTime();
        redactor.redact(new ModelRequest(RUN, "sys", turns, List.of(), Map.of()));

        assertTrue((System.nanoTime() - started) / 1_000_000 < 5_000);
    }

    private static final String NEW_KEY = "AKIA" + "ABCDEFGHIJKLMNOP";

    @Test
    void redactsTheCopyOfAnAnswerKnownValuesByTheirPlaceholderAndNewOnesByTheAnswerPlaceholder() {
        var out = redactor.redact(request(RUN, "sys", user("task"), tool("c1", "key=" + KEY)));
        var placeholder = text(out.request().conversation().getLast()).substring("key=".length());
        var original = List.of(new RequestedTool(
                "t1", "edit", Map.of("old", KEY, "nested", List.of(Map.of("deep", "x " + NEW_KEY + " " + KEY)))));

        var copy = redactor.redactAnswer(out.mapping(), "thinks " + KEY, "says " + NEW_KEY, original);

        assertEquals("thinks " + placeholder, copy.reasoning());
        assertEquals("says [redacted:aws-access-key:answer]", copy.text());
        var arguments = copy.toolCalls().getFirst().arguments();
        assertEquals(placeholder, arguments.get("old"));
        assertEquals(
                List.of(Map.of("deep", "x [redacted:aws-access-key:answer] " + placeholder)),
                arguments.get("nested"));
        // The answer that the agent gets is not touched.
        assertEquals(KEY, original.getFirst().arguments().get("old"));
        assertEquals(NEW_KEY, out.mapping().restore("[redacted:aws-access-key:answer]".replace("[redacted:aws-access-key:answer]", NEW_KEY)));
    }

    @Test
    void redactingAnAnswerLeavesPlaceholdersAndNullsAlone() {
        var out = redactor.redact(request(RUN, "sys", user("task")));

        var copy = redactor.redactAnswer(out.mapping(), null, "see [redacted:email:abcd1234-1]", List.of());

        assertEquals(null, copy.reasoning());
        assertEquals("see [redacted:email:abcd1234-1]", copy.text());
    }

    /** The gateway keeps no state: placeholders hold because the whole conversation is sent, summary and all. */
    @Test
    void placeholdersKeepTheirMeaningAcrossASummary() {
        var task = user("use " + TOKEN);
        var before = redactor.redact(request(RUN, "sys", task, assistant("{}"), tool("c1", "key=" + KEY)));
        var tokenPlaceholder = text(before.request().conversation().getFirst()).substring("use ".length());
        var keyPlaceholder = text(before.request().conversation().getLast()).substring("key=".length());
        var later = "AKIA" + "ABCDEFGHIJKLMNOP";

        // The summary and the prompt again, after all earlier turns.
        var after = redactor.redact(request(
                RUN,
                "sys",
                task,
                assistant("{}"),
                tool("c1", "key=" + KEY),
                assistant("{\"summary\":\"the file holds " + keyPlaceholder + "\"}"),
                task,
                tool("c2", "key=" + later)));

        // The placeholder of a turn that only precedes the summary is restored in a later tool call.
        var call = after.mapping().restore(new RequestedTool("t1", "write_file", Map.of("content", keyPlaceholder)));
        assertEquals(KEY, call.arguments().get("content"));
        assertEquals("use " + tokenPlaceholder, text(after.request().conversation().get(4)));
        var laterPlaceholder = text(after.request().conversation().getLast()).substring("key=".length());
        assertFalse(laterPlaceholder.equals(keyPlaceholder));
        assertFalse(laterPlaceholder.equals(tokenPlaceholder));
        assertTrue(laterPlaceholder.endsWith("-3]"), laterPlaceholder);
    }
}
