package dev.asf.llmgateway.rest;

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
                return Optional.of(new BudgetCheck(
                        new BigDecimal("6"), new BigDecimal("6.12"), new BigDecimal("40"), new BigDecimal("6.12"),
                        "claude", "high"));
            };
            return new SynchronousCommandBus(List.of(new CompleteConversationCommandHandler(
                    (_, _) -> {
                        throw new AssertionError("The provider must not be called");
                    },
                    10,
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

    private void complete(RunId runId) {
        new HttpLlmClient(RestClient.create("http://localhost:" + port))
                .complete(new CompletionRequest(runId, "system", List.of(), List.of(), Map.of()));
    }

    private static int status(LlmException failure) {
        return ((RestClientResponseException) failure.getCause()).getStatusCode().value();
    }
}
