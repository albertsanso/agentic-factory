package dev.asf.agentworker.core;

import dev.asf.agentexecution.api.AgentTask;
import dev.asf.agentexecution.api.ClaimedRun;
import dev.asf.agentexecution.api.RiskClaim;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.agentexecution.api.RunResult;
import dev.asf.agentexecution.api.StageOutput;
import dev.asf.agentworker.core.domain.model.AgentLimits;
import dev.asf.llmgateway.api.Completion;
import dev.asf.llmgateway.api.CompletionRequest;
import dev.asf.llmgateway.api.ToolCall;
import dev.asf.llmgateway.api.ToolOutput;
import dev.asf.llmgateway.api.Turn;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentTest {

    private final Deque<Completion> answers = new ArrayDeque<>();
    private final List<CompletionRequest> requests = new ArrayList<>();

    private final FakeToolbox toolbox = new FakeToolbox();
    private final Agent agent = new Agent(
            request -> {
                requests.add(request);
                return answers.remove();
            },
            toolbox,
            new AgentLimits(4, 1, Duration.ofMillis(1)));

    @Test
    void returnsTheOutputAndPassesEarlierStagesToTheModel() {
        answers.add(completed("""
                {"outcome": "done", "summary": "Tested", "output": "# Tests"}"""));

        assertEquals(new RunResult.Succeeded("Tested", "# Tests"), perform(run("tester")));

        var prompt = requests.getFirst().conversation().getFirst().user();
        assertTrue(prompt.contains("Add a health endpoint"));
        assertTrue(prompt.contains("class Health {}"));
    }

    @Test
    void sendsThePromptOfTheClaimToTheModel() {
        answers.add(completed("""
                {"outcome": "done", "summary": "s", "output": "o"}"""));

        perform(run("tester"));

        assertTrue(requests.getFirst().system().startsWith("You test."));
    }

    @Test
    void reportsTheRiskThatTheAgentRaises() {
        answers.add(completed("""
                {"outcome": "done", "summary": "s", "output": "o", "risk_tier": 3,
                 "risk_reason": "It decides who may log in"}"""));
        answers.add(completed("""
                {"outcome": "defects", "summary": "s", "output": "o", "risk_tier": 2, "risk_reason": "Loses data"}"""));

        assertEquals(
                new RunResult.Succeeded("s", "o", new RiskClaim(new RiskTier(3), "It decides who may log in")),
                perform(run("tester")));
        assertEquals(
                new RunResult.DefectsFound("s", "o", new RiskClaim(new RiskTier(2), "Loses data")),
                perform(run("tester")));
        var rules = requests.getFirst().system();
        assertTrue(rules.contains("risk_tier"));
    }

    @Test
    void claimsNothingWhenTheAgentSaysNone() {
        answers.add(completed("""
                {"outcome": "done", "summary": "s", "output": "o", "risk_tier": "none", "risk_reason": ""}"""));

        assertEquals(new RunResult.Succeeded("s", "o"), perform(run("tester")));
    }

    @Test
    void asksAgainForAClaimWithoutAReasonOrWithAnUnknownTier() {
        answers.add(completed("""
                {"outcome": "done", "summary": "s", "output": "o", "risk_tier": 3, "risk_reason": " "}"""));
        answers.add(completed("""
                {"outcome": "done", "summary": "s", "output": "o", "risk_tier": 3, "risk_reason": "Payments"}"""));

        assertEquals(
                new RunResult.Succeeded("s", "o", new RiskClaim(new RiskTier(3), "Payments")), perform(run("tester")));
        assertTrue(requests.getLast().conversation().getLast().user().contains("required format"));

        answers.add(completed("""
                {"outcome": "done", "summary": "s", "output": "o", "risk_tier": 4, "risk_reason": "Very"}"""));
        answers.add(completed("""
                {"outcome": "done", "summary": "s", "output": "o", "risk_tier": "high", "risk_reason": "Very"}"""));
        assertInstanceOf(RunResult.Failed.class, perform(run("tester")));
    }

    @Test
    void failsWhenTheAgentIsBlocked() {
        answers.add(completed("""
                {"outcome": "blocked", "summary": "Which port?", "output": ""}"""));

        assertEquals(new RunResult.Failed("Which port?"), perform(run("tester")));
    }

    @Test
    void reportsDefectsWithTheirFindings() {
        answers.add(completed("""
                {"outcome": "defects", "summary": "Wrong status", "output": "Health.java returns 500"}"""));

        assertEquals(
                new RunResult.DefectsFound("Wrong status", "Health.java returns 500"), perform(run("tester")));
    }

    @Test
    void asksAgainForDefectsWithoutFindings() {
        answers.add(completed("""
                {"outcome": "defects", "summary": "Wrong", "output": "  "}"""));
        answers.add(completed("""
                {"outcome": "defects", "summary": "Wrong", "output": "Health.java returns 500"}"""));

        assertEquals(new RunResult.DefectsFound("Wrong", "Health.java returns 500"), perform(run("tester")));
        assertTrue(requests.getLast().conversation().getLast().user().contains("required format"));
    }

    @Test
    void marksTheEarlierReportThatFoundDefects() {
        answers.add(completed("""
                {"outcome": "done", "summary": "s", "output": "o"}"""));

        perform(run(
                "tester",
                new StageOutput("implement", "coder", "class Health {}", false),
                new StageOutput("test", "tester", "It returns 500", true)));

        var prompt = requests.getFirst().conversation().getFirst().user();
        assertTrue(prompt.contains("<previous_stage name=\"implement\" agent=\"coder\">"));
        assertTrue(prompt.contains("<previous_stage name=\"test\" agent=\"tester\" defects_found=\"true\">"));
    }

    @Test
    void repairsATruncatedAnswerOnce() {
        answers.add(new Completion("{\"outcome\": \"do", List.of(), "{}", Completion.Outcome.TRUNCATED, "m", 1, 1));
        answers.add(completed("""
                {"outcome": "done", "summary": "Short", "output": "ok"}"""));

        assertEquals(new RunResult.Succeeded("Short", "ok"), perform(run("tester")));
        assertTrue(requests.getLast().conversation().getLast().user().contains("cut off"));
    }

    @Test
    void givesUpAfterTwoUnusableAnswers() {
        answers.add(completed("not json"));
        answers.add(completed("{}"));

        assertInstanceOf(RunResult.Failed.class, perform(run("tester")));
        assertEquals(2, requests.size());
    }

    @Test
    void failsWhenTheModelRefuses() {
        answers.add(new Completion("", List.of(), "{}", Completion.Outcome.REFUSED, "m", 1, 0));

        assertEquals(new RunResult.Failed("The model declined the task"), perform(run("tester")));
    }

    @Test
    void failsWithoutAPromptAndWithoutCallingTheModel() {
        assertInstanceOf(RunResult.Failed.class, perform(run("architect")));
        assertTrue(requests.isEmpty());
    }

    @Test
    void runsToolsAndOnlyEverAddsToTheConversation() {
        answers.add(toolCalls("a", "b"));
        answers.add(toolCalls("c"));
        answers.add(completed("""
                {"outcome": "done", "summary": "s", "output": "o"}"""));

        assertEquals(new RunResult.Succeeded("s", "o"), perform(run("tester")));

        assertEquals(
                List.of("a", "b", "c"), toolbox.calls.stream().map(ToolCall::id).toList());
        var last = requests.getLast().conversation();
        assertEquals(
                List.of(
                        last.getFirst(),
                        Turn.assistant("raw [a, b]"),
                        Turn.toolOutputs(List.of(
                                new ToolOutput("a", "output 1", false), new ToolOutput("b", "output 2", false))),
                        Turn.assistant("raw [c]"),
                        Turn.toolOutputs(List.of(new ToolOutput("c", "output 3", false)))),
                last);
        assertEquals(last.subList(0, 3), requests.get(1).conversation());
        assertTrue(toolbox.closed);
    }

    @Test
    void stopsAfterTheAllowedNumberOfModelCalls() {
        for (int i = 0; i < 4; i++) {
            answers.add(toolCalls("x"));
        }

        assertEquals(new RunResult.Failed("Not finished after 4 model calls"), perform(run("tester")));
    }

    @Test
    void leavesTheRunToAnotherAttemptWhenTheSandboxIsLost() {
        toolbox.broken = true;
        answers.add(toolCalls("a"));

        assertThrows(ToolsUnavailableException.class, () -> perform(run("tester")));
        assertTrue(toolbox.closed);
    }

    private static Completion toolCalls(String... ids) {
        var calls = Stream.of(ids)
                .map(id -> new ToolCall(id, "read_file", Map.of()))
                .toList();
        return new Completion(
                "", calls, "raw " + List.of(ids), Completion.Outcome.TOOL_CALLS, "m", 1, 1);
    }

    private RunResult perform(ClaimedRun run) {
        try {
            return agent.perform(run);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Completion completed(String text) {
        return new Completion(text, List.of(), "raw " + text, Completion.Outcome.COMPLETED, "m", 1, 1);
    }

    private static ClaimedRun run(String role) {
        return run(role, new StageOutput("implement", "coder", "class Health {}", false));
    }

    private static ClaimedRun run(String role, StageOutput... previous) {
        var task = new AgentTask(new WorkItemId(UUID.randomUUID()), "test", role, "demo", "Add a health endpoint",
                role.equals("tester") ? "You test." : null);
        return new ClaimedRun(
                new RunId(UUID.randomUUID()),
                1,
                "token",
                task,
                List.of(previous),
                Duration.ofSeconds(60));
    }
}
