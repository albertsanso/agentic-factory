package dev.asf.agentexecution.client;

import dev.asf.agentexecution.api.ClaimedRun;
import dev.asf.agentexecution.api.RunQueue;
import dev.asf.agentexecution.api.RunResult;
import dev.asf.platform.kernel.RunId;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;

public class HttpRunQueue implements RunQueue {

    private final RestClient http;

    public HttpRunQueue(RestClient http) {
        this.http = http;
    }

    @Override
    public Optional<ClaimedRun> claim() {
        return Optional.ofNullable(http.post().uri("/runs/claim").retrieve().body(ClaimedRun.class));
    }

    @Override
    public boolean renew(RunId runId, int attempt) {
        var response = http.put()
                .uri("/runs/{id}/attempts/{attempt}/lease", runId, attempt)
                .retrieve()
                .onStatus(HttpStatus.CONFLICT::equals, (_, _) -> {})
                .toBodilessEntity();
        return response.getStatusCode().is2xxSuccessful();
    }

    @Override
    public void finish(RunId runId, int attempt, RunResult result) {
        var outcome =
                switch (result) {
                    case RunResult.Succeeded _ -> "succeeded";
                    case RunResult.Failed _ -> "failed";
                    case RunResult.DefectsFound _ -> "defects-found";
                };
        http.post()
                .uri("/runs/{id}/attempts/{attempt}/{outcome}", runId, attempt, outcome)
                .body(result)
                .retrieve()
                .toBodilessEntity();
    }
}
