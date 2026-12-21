package dev.asf.execution.client;

import dev.asf.execution.api.ChangeSet;
import dev.asf.execution.api.Command;
import dev.asf.execution.api.CommandResult;
import dev.asf.execution.api.EgressRequest;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxException.Reason;
import dev.asf.execution.api.SandboxId;
import dev.asf.execution.api.SandboxSpec;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.http.ProblemDetail;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

public class HttpSandboxClient implements SandboxApi {

    private final RestClient http;

    public HttpSandboxClient(RestClient http) {
        this.http = http;
    }

    @Override
    public void create(SandboxSpec spec) {
        call(() -> http.post().uri("/sandboxes").body(spec).retrieve().toBodilessEntity());
    }

    @Override
    public CommandResult run(SandboxId id, Command command) {
        return call(() -> http.post()
                .uri("/sandboxes/{runId}/{attempt}/commands", id.runId(), id.attempt())
                .body(command)
                .retrieve()
                .body(CommandResult.class));
    }

    @Override
    public Optional<ChangeSet> changes(SandboxId id) {
        return Optional.ofNullable(call(() -> http.get()
                .uri("/sandboxes/{runId}/{attempt}/changes", id.runId(), id.attempt())
                .retrieve()
                .body(ChangeSet.class)));
    }

    @Override
    public List<EgressRequest> egress(SandboxId id) {
        return List.of(call(() -> http.post()
                .uri("/sandboxes/{runId}/{attempt}/egress", id.runId(), id.attempt())
                .retrieve()
                .body(EgressRequest[].class)));
    }

    @Override
    public void destroy(SandboxId id) {
        call(() -> http.delete()
                .uri("/sandboxes/{runId}/{attempt}", id.runId(), id.attempt())
                .retrieve()
                .toBodilessEntity());
    }

    @Override
    public List<String> repositories() {
        return List.of(call(() -> http.get().uri("/repositories").retrieve().body(String[].class)));
    }

    private static <T> T call(Supplier<T> request) {
        try {
            return request.get();
        } catch (RestClientResponseException e) {
            var problem = e.getResponseBodyAs(ProblemDetail.class);
            var message = problem == null || problem.getDetail() == null ? e.getMessage() : problem.getDetail();
            var reason =
                    switch (e.getStatusCode().value()) {
                        case 410 -> Reason.LOST;
                        case 503 -> Reason.UNAVAILABLE;
                        default -> Reason.REJECTED;
                    };
            throw new SandboxException(reason, message, e);
        } catch (ResourceAccessException e) {
            throw new SandboxException(Reason.UNAVAILABLE, "Execution service not reachable: " + e.getMessage(), e);
        }
    }
}
