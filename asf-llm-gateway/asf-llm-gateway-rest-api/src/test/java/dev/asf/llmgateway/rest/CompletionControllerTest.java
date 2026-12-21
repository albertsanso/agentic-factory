package dev.asf.llmgateway.rest;

import tools.jackson.databind.json.JsonMapper;
import org.springframework.http.MediaType;
import dev.asf.llmgateway.core.domain.model.ModelAnswer;
import dev.asf.llmgateway.api.Completion;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.governance.api.BudgetCheck;
import dev.asf.governance.api.BudgetGuard;
import dev.asf.llmgateway.api.CompletionRequest;
import dev.asf.llmgateway.api.LlmException;
import dev.asf.llmgateway.client.HttpLlmClient;
import dev.asf.llmgateway.core.RunAllowance;
import dev.asf.llmgateway.core.UsageRecorder;
import dev.asf.llmgateway.core.application.completeconversation.CompleteConversationCommandHandler;
import dev.asf.llmgateway.core.domain.model.PriceList;
import dev.asf.platform.kernel.RunId;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.SynchronousCommandBus;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/** What the client of the gateway makes of a call that is refused for its budget. */
@SpringBootTest(classes = CompletionControllerTest.Gateway.class, webEnvironment = WebEnvironment.RANDOM_PORT)
class CompletionControllerTest {

    private static final RunId USED_UP = new RunId(new UUID(0, 1));
    private static final RunId UNCHECKABLE = new RunId(new UUID(0, 2));
    private static final RunId ANSWERED = new RunId(new UUID(0, 3));

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @Import(CompletionController.class)
    static class Gateway {

        @Bean(destroyMethod = "close")
        UsageRecorder usageRecorder() {
            return new UsageRecorder(_ -> true, new PriceList(Map.of()), Clock.systemUTC());
        }

        @Bean
        CommandBus commandBus(UsageRecorder usage) {
            BudgetGuard guard = runId -> {
                if (runId.equals(UNCHECKABLE)) {
                    throw new IllegalStateException("The control plane is down");
                }
                var spent = new BigDecimal(runId.equals(ANSWERED) ? "0" : "6.12");
                return Optional.of(new BudgetCheck(
                        new BigDecimal("6"), spent, new BigDecimal("40"), spent, "claude", "high"));
            };
            return new SynchronousCommandBus(List.of(new CompleteConversationCommandHandler(
                    // Answers as the system prompt says, if the call allows a summary.
                    (route, request) -> {
                        if (!request.runId().equals(ANSWERED)) {
                            throw new AssertionError("The provider must not be called");
                        }
                        var outcome = route.compactAtTokens() == null
                                ? ModelAnswer.Outcome.COMPLETED
                                : ModelAnswer.Outcome.valueOf(request.system());
                        return new ModelAnswer("", List.of(), "{}", outcome, "claude", 1, 1, List.of());
                    },
                    10,
                    150_000,
                    usage,
                    new RunAllowance(guard, usage),
                    new dev.asf.llmgateway.core.Redactor(java.util.Set.of()))));
        }
    }

    @LocalServerPort
    int port;

    @Test
    void aUsedUpBudgetIsNotTriedAgainAndSaysWhy() {
        var failure = assertThrows(LlmException.class, () -> complete(USED_UP));

        assertFalse(failure.isRetryable());
        assertEquals("The budget of this run is used up: $6.12 of $6.00 spent", failure.getMessage());
        assertEquals(402, status(failure));
    }

    @Test
    void aBudgetThatCannotBeCheckedIsTriedAgain() {
        var failure = assertThrows(LlmException.class, () -> complete(UNCHECKABLE));

        assertTrue(failure.isRetryable());
        assertEquals(503, status(failure));
    }

    @Test
    void bothOutcomesOfASummaryArrive() {
        var client = new HttpLlmClient(RestClient.create("http://localhost:" + port));

        for (var outcome : List.of(Completion.Outcome.COMPACTED, Completion.Outcome.NOT_COMPACTED)) {
            var request = new CompletionRequest(ANSWERED, outcome.name(), List.of(), List.of(), Map.of(), 1, true);

            assertEquals(outcome, client.complete(request).outcome());
        }
    }

    @Test
    void aRequestWithoutTheFieldIsNotAllowedASummary() {
        var answer = RestClient.create("http://localhost:" + port)
                .post()
                .uri("/completions")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"runId": %s, "system": "COMPACTED", "conversation": [], "tools": [], "outputSchema": {}}
                        """.formatted(JsonMapper.shared().writeValueAsString(ANSWERED)))
                .retrieve()
                .body(Completion.class);

        assertEquals(Completion.Outcome.COMPLETED, answer.outcome());
    }

    private void complete(RunId runId) {
        new HttpLlmClient(RestClient.create("http://localhost:" + port))
                .complete(new CompletionRequest(runId, "system", List.of(), List.of(), Map.of()));
    }

    private static int status(LlmException failure) {
        return ((RestClientResponseException) failure.getCause()).getStatusCode().value();
    }
}
