package dev.asf.agentexecution.client;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import java.util.Objects;
import dev.asf.platform.kernel.Patch;
import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.CodeMerge;
import dev.asf.agentexecution.api.RunAccess;
import dev.asf.agentexecution.api.RunNotHeldException;
import dev.asf.agentexecution.api.RunGrant;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.security.RepeatedCall;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;

public class HttpRunAccess implements RunAccess {

    private final RestClient http;

    public HttpRunAccess(RestClient http) {
        this.http = http;
    }

    @Override
    public Optional<RunGrant> find(String token) {
        return Optional.ofNullable(RepeatedCall.of(() -> http.post()
                        .uri("/run-grants")
                        .body(Map.of("token", token))
                        .retrieve()
                        .body(RunGrant.class)))
                .map(grant -> grant.withToken(token));
    }

    @Override
    public Optional<CodeChange> startingChange(String token, RunId runId, int attempt) {
        var response = fetch("/runs/{id}/attempts/{attempt}/start", token, runId, attempt);
        // The status tells whether there is a change: the patch of a change may be empty, and so the body null.
        if (response.getStatusCode() == HttpStatus.NO_CONTENT) {
            return Optional.empty();
        }
        var headers = response.getHeaders();
        var body = response.getBody();
        return Optional.of(new CodeChange(
                Objects.requireNonNull(headers.getFirst("X-Base-Commit"), "X-Base-Commit is missing"),
                Patch.of(body == null ? new byte[0] : body),
                Boolean.parseBoolean(headers.getFirst("X-Three-Way"))));
    }

    @Override
    public Optional<CodeMerge> startingMerge(String token, RunId runId, int attempt) {
        var response = fetch("/runs/{id}/attempts/{attempt}/start/merge", token, runId, attempt);
        if (response.getStatusCode() == HttpStatus.NO_CONTENT) {
            return Optional.empty();
        }
        var body = response.getBody() == null ? new byte[0] : response.getBody();
        var ancestor = Integer.parseInt(Objects.requireNonNull(
                response.getHeaders().getFirst("X-Ancestor-Length"), "X-Ancestor-Length is missing"));
        return Optional.of(new CodeMerge(
                Patch.of(Arrays.copyOfRange(body, 0, ancestor)),
                Patch.of(Arrays.copyOfRange(body, ancestor, body.length))));
    }

    private ResponseEntity<byte[]> fetch(String path, String token, RunId runId, int attempt) {
        return RepeatedCall.of(() -> http.post()
                .uri(path, runId, attempt)
                .body(Map.of("token", token))
                .accept(MediaType.APPLICATION_OCTET_STREAM, MediaType.APPLICATION_PROBLEM_JSON)
                .retrieve()
                .onStatus(HttpStatus.CONFLICT::equals, (_, _) -> {
                    throw new RunNotHeldException("The token does not belong to attempt %d of run %s".formatted(attempt, runId));
                })
                .toEntity(byte[].class));
    }

    @Override
    public boolean openWorkspace(RunId runId, int attempt) {
        return http.put()
                .uri("/runs/{id}/attempts/{attempt}/workspace", runId, attempt)
                .retrieve()
                .onStatus(HttpStatus.CONFLICT::equals, (_, _) -> {})
                .toBodilessEntity()
                .getStatusCode()
                .is2xxSuccessful();
    }
}
