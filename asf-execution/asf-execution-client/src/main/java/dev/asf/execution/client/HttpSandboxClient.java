package dev.asf.execution.client;

import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import java.util.Objects;
import dev.asf.platform.kernel.Patch;
import dev.asf.execution.api.ApplicationRequest;
import dev.asf.execution.api.ApplicationResponse;
import dev.asf.execution.api.ApplicationStart;
import dev.asf.execution.api.ApplicationStarted;
import dev.asf.execution.api.ApplicationWire;
import dev.asf.execution.api.ChangeSet;
import dev.asf.execution.api.Command;
import dev.asf.execution.api.CommandResult;
import dev.asf.execution.api.EgressRequest;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxException.Reason;
import dev.asf.execution.api.SandboxId;
import dev.asf.execution.api.SandboxPurpose;
import dev.asf.execution.api.SandboxSpec;
import java.io.DataInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.http.HttpRequest;
import org.springframework.http.ProblemDetail;
import org.springframework.web.client.RestClient.RequestHeadersSpec.ConvertibleClientHttpResponse;
import tools.jackson.databind.json.JsonMapper;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

public class HttpSandboxClient implements SandboxApi {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final RestClient http;

    public HttpSandboxClient(RestClient http) {
        this.http = http;
    }

    @Override
    public void create(SandboxSpec spec) {
        if (spec.merge() != null) {
            merge(spec);
            return;
        }
        var start = spec.start();
        call(() -> {
            var request = http.put()
                    .uri(
                            // Absent for work, so that an execution process of the previous release accepts it.
                            "/sandboxes/{runId}/{attempt}?repository={repository}"
                                    + (spec.purpose() == SandboxPurpose.WORK ? "" : "&purpose=" + spec.purpose())
                                    + (spec.application() == null
                                            ? ""
                                            : "&port=" + spec.application().port()
                                                    + "&lifetime=" + spec.application().lifetime()),
                            spec.id().runId().value(),
                            spec.id().attempt(),
                            spec.repository())
                    .contentType(MediaType.APPLICATION_OCTET_STREAM);
            if (start != null) {
                request.header("X-Base-Commit", start.baseCommit())
                        .header("X-Three-Way", Boolean.toString(start.threeWay()));
            }
            return request.body(start == null ? new byte[0] : start.patch().bytes())
                    .retrieve()
                    .toBodilessEntity();
        });
    }

    /** A path of its own, so that an execution process of the previous release refuses it and does not ignore it. */
    private void merge(SandboxSpec spec) {
        var ours = spec.start().patch().bytes();
        var ancestor = spec.merge().ancestor().bytes();
        var theirs = spec.merge().theirs().bytes();
        var body = ByteBuffer.allocate(Math.addExact(Math.addExact(ours.length, ancestor.length), theirs.length))
                .put(ours)
                .put(ancestor)
                .put(theirs)
                .array();
        call(() -> http.put()
                .uri(
                        "/sandboxes/{runId}/{attempt}/merge?repository={repository}&ours={ours}&ancestor={ancestor}",
                        spec.id().runId().value(),
                        spec.id().attempt(),
                        spec.repository(),
                        ours.length,
                        ancestor.length)
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header("X-Base-Commit", spec.start().baseCommit())
                .body(body)
                .retrieve()
                .toBodilessEntity());
    }

    @Override
    public List<String> conflicts(SandboxId id) {
        return List.of(call(() -> http.get()
                .uri("/sandboxes/{runId}/{attempt}/conflicts", id.runId(), id.attempt())
                .retrieve()
                .body(String[].class)));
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
        var response = call(() -> http.get()
                .uri("/sandboxes/{runId}/{attempt}/changes", id.runId(), id.attempt())
                .accept(MediaType.APPLICATION_OCTET_STREAM, MediaType.APPLICATION_PROBLEM_JSON)
                .retrieve()
                .toEntity(byte[].class));
        // The status tells whether there is a change: an empty patch is one, and its body may arrive as null.
        if (response.getStatusCode() == HttpStatus.NO_CONTENT) {
            return Optional.empty();
        }
        var body = response.getBody();
        return Optional.of(new ChangeSet(
                Objects.requireNonNull(response.getHeaders().getFirst("X-Base-Commit"), "X-Base-Commit is missing"),
                Patch.of(body == null ? new byte[0] : body)));
    }

    @Override
    public List<EgressRequest> egress(SandboxId id) {
        return List.of(call(() -> http.post()
                .uri("/sandboxes/{runId}/{attempt}/egress", id.runId(), id.attempt())
                .retrieve()
                .body(EgressRequest[].class)));
    }

    @Override
    public Optional<byte[]> readFile(SandboxId id, String path) {
        var response = call(() -> http.get()
                .uri("/sandboxes/{runId}/{attempt}/files?path={path}", id.runId(), id.attempt(), path)
                .accept(MediaType.APPLICATION_OCTET_STREAM, MediaType.APPLICATION_PROBLEM_JSON)
                .retrieve()
                .toEntity(byte[].class));
        if (response.getStatusCode() == HttpStatus.NO_CONTENT) {
            return Optional.empty();
        }
        var body = response.getBody();
        return Optional.of(body == null ? new byte[0] : body);
    }

    @Override
    public void destroy(SandboxId id) {
        call(() -> http.delete()
                .uri("/sandboxes/{runId}/{attempt}", id.runId(), id.attempt())
                .retrieve()
                .toBodilessEntity());
    }

    @Override
    public ApplicationStarted startApplication(SandboxId id, ApplicationStart start) {
        return call(() -> http.post()
                .uri("/sandboxes/{runId}/{attempt}/application", id.runId(), id.attempt())
                .body(start)
                .retrieve()
                .body(ApplicationStarted.class));
    }

    @Override
    public ApplicationResponse request(SandboxId id, ApplicationRequest request) {
        var head = JSON.writeValueAsBytes(
                new ApplicationWire.RequestHead(request.method(), request.path(), request.headers()));
        var message = ByteBuffer.allocate(4 + head.length + request.body().length)
                .putInt(head.length)
                .put(head)
                .put(request.body())
                .array();
        return call(() -> http.post()
                .uri("/sandboxes/{runId}/{attempt}/requests", id.runId(), id.attempt())
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(message)
                // Left open, as the body arrives while it is read.
                .exchange((sent, response) -> answer(sent, response), false));
    }

    private static ApplicationResponse answer(HttpRequest sent, ConvertibleClientHttpResponse response)
            throws IOException {
        var complete = false;
        try {
            if (response.getStatusCode().isError()) {
                var problem = response.bodyTo(ProblemDetail.class);
                throw new SandboxException(
                        reason(response.getStatusCode().value()),
                        problem == null || problem.getDetail() == null
                                ? "The execution service answered " + response.getStatusCode()
                                : problem.getDetail());
            }
            var in = new DataInputStream(response.getBody());
            var answer = JSON.readValue(in.readNBytes(in.readInt()), ApplicationWire.ResponseHead.class);
            var body = new FilterInputStream(in) {
                @Override
                public void close() {
                    response.close();
                }
            };
            complete = true;
            return new ApplicationResponse(answer.status(), answer.headers(), body);
        } finally {
            if (!complete) {
                response.close();
            }
        }
    }

    private static Reason reason(int status) {
        return switch (status) {
            case 410 -> Reason.LOST;
            case 503 -> Reason.UNAVAILABLE;
            default -> Reason.REJECTED;
        };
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
            throw new SandboxException(reason(e.getStatusCode().value()), message, e);
        } catch (ResourceAccessException e) {
            throw new SandboxException(Reason.UNAVAILABLE, "Execution service not reachable: " + e.getMessage(), e);
        }
    }
}
