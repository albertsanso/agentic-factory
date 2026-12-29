package dev.asf.llmgateway.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import dev.asf.governance.client.HttpBudgetGuard;
import dev.asf.llmgateway.core.ModelFailure;
import dev.asf.llmgateway.core.RunAllowance;
import dev.asf.llmgateway.core.UsageRecorder;
import dev.asf.llmgateway.core.domain.model.PriceList;
import dev.asf.platform.kernel.RunId;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

/** The budget check while a replica of the control plane is lost. */
class BudgetCheckRepeatTest {

    private static final RunId RUN = new RunId(new UUID(0, 1));
    private static final int LOST = 0;

    private final AtomicInteger asked = new AtomicInteger();
    private int[] statuses = {200};
    private HttpServer controlPlane;
    private UsageRecorder usage;
    private RunAllowance allowance;

    @BeforeEach
    void start() throws IOException {
        controlPlane = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        controlPlane.createContext("/", exchange -> {
            int status = statuses[Math.min(asked.getAndIncrement(), statuses.length - 1)];
            if (status == 200) {
                var body = """
                        {"runBudgetUsd": 6, "runCostUsd": 1, "workItemBudgetUsd": 40, "workItemCostUsd": 1,
                         "model": "claude", "effort": "high"}""".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            } else if (status != LOST) {
                exchange.sendResponseHeaders(status, -1);
            }
            exchange.close();
        });
        controlPlane.start();
        usage = new UsageRecorder(_ -> true, new PriceList(Map.of()), Clock.systemUTC());
        allowance = new RunAllowance(
                new HttpBudgetGuard(RestClient.create("http://127.0.0.1:" + controlPlane.getAddress().getPort())),
                usage);
    }

    @AfterEach
    void stop() {
        controlPlane.stop(0);
        usage.close();
    }

    private void answers(int... next) {
        asked.set(0);
        statuses = next;
    }

    @Test
    void asksAgainAndGoesOnWithTheAnswer() {
        answers(LOST, 503, 200);

        assertThat(allowance.require(RUN).model()).isEqualTo("claude");
        assertThat(asked).hasValue(3);
    }

    @Test
    void withoutAnyAnswerTheCallIsOneToTryAgain() {
        answers(502);

        assertThatThrownBy(() -> allowance.require(RUN))
                .isInstanceOfSatisfying(ModelFailure.class, failure -> assertThat(failure.isRetryable())
                        .isTrue());
        assertThat(asked).hasValue(3);
    }

    @Test
    void withoutAnyAnswerARunGoesOnWithWhatWasLeftOfItsBudget() {
        allowance.require(RUN);
        answers(503);
        assertThat(allowance.require(RUN).model()).isEqualTo("claude");

        allowance.spent(RUN, new BigDecimal("5"));
        assertThatThrownBy(() -> allowance.require(RUN)).isInstanceOf(ModelFailure.class);
    }

    @Test
    void anUnknownRunIsNotAskedForAgain() {
        answers(404);

        assertThatThrownBy(() -> allowance.require(RUN))
                .isInstanceOfSatisfying(ModelFailure.class, failure -> assertThat(failure.isRetryable())
                        .isFalse());
        assertThat(asked).hasValue(1);
    }
}
