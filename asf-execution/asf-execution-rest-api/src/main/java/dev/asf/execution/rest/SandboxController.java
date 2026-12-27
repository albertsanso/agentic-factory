package dev.asf.execution.rest;

import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.http.MediaType;
import dev.asf.platform.kernel.Patch;
import dev.asf.execution.api.ApplicationStarted;
import dev.asf.execution.api.ApplicationWire;
import dev.asf.execution.api.Command;
import dev.asf.execution.api.HttpHeader;
import dev.asf.execution.core.application.requestapplication.RequestApplicationCommand;
import dev.asf.execution.core.application.startapplication.StartApplicationCommand;
import dev.asf.execution.core.domain.model.Application;
import dev.asf.execution.core.domain.model.ApplicationRequest;
import dev.asf.execution.core.domain.model.ApplicationResponse;
import dev.asf.execution.core.domain.model.ApplicationStart;
import dev.asf.execution.core.domain.model.Header;
import dev.asf.execution.core.domain.model.StartedApplication;
import jakarta.servlet.http.HttpServletResponse;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.time.Duration;
import tools.jackson.databind.json.JsonMapper;
import dev.asf.execution.api.CommandResult;
import dev.asf.execution.api.EgressRequest;
import dev.asf.execution.core.SandboxFailure;
import dev.asf.execution.core.application.createsandbox.CreateSandboxCommand;
import dev.asf.execution.core.application.destroysandbox.DestroySandboxCommand;
import dev.asf.execution.core.application.drainegress.DrainEgressCommand;
import dev.asf.execution.core.application.findconflicts.FindConflictsQuery;
import dev.asf.execution.core.application.findsandboxchanges.FindSandboxChangesQuery;
import dev.asf.execution.core.application.readsandboxfile.ReadSandboxFileQuery;
import dev.asf.execution.core.application.runprogram.RunProgramCommand;
import dev.asf.execution.core.domain.model.Changes;
import dev.asf.execution.core.domain.model.Merge;
import dev.asf.execution.core.domain.model.EgressRecord;
import dev.asf.execution.core.domain.model.Program;
import dev.asf.execution.core.domain.model.Purpose;
import dev.asf.execution.core.domain.model.ProgramResult;
import dev.asf.execution.core.domain.model.SandboxKey;
import dev.asf.platform.kernel.RunId;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.DomainCommand;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/sandboxes")
public class SandboxController {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final CommandBus commands;
    private final QueryBus queries;

    public SandboxController(CommandBus commands, QueryBus queries) {
        this.commands = commands;
        this.queries = queries;
    }

    /**
     * Creates the sandbox, or replaces it. With {@code X-Base-Commit} it starts from the change in the body, a patch as
     * raw bytes against that commit; without it, from the head of the repository, and the body must be empty.
     */
    @PutMapping("/{runId}/{attempt}")
    public ResponseEntity<ProblemDetail> create(
            @PathVariable UUID runId,
            @PathVariable int attempt,
            @RequestParam String repository,
            @RequestParam(name = "purpose", defaultValue = "WORK") String purpose,
            @RequestHeader(name = "X-Base-Commit", required = false) String baseCommit,
            @RequestHeader(name = "X-Three-Way", defaultValue = "false") boolean threeWay,
            @RequestParam(name = "port", required = false) Integer port,
            @RequestParam(name = "lifetime", required = false) Duration lifetime,
            @RequestBody(required = false) byte[] patch) {
        var bytes = patch == null ? new byte[0] : patch;
        if (baseCommit == null && bytes.length > 0) {
            var problem = ProblemDetail.forStatusAndDetail(
                    HttpStatus.BAD_REQUEST, "A change to start from needs X-Base-Commit");
            return ResponseEntity.badRequest().body(problem);
        }
        push(new CreateSandboxCommand(
                key(runId, attempt),
                repository,
                baseCommit == null ? null : new Changes(baseCommit, Patch.of(bytes), threeWay),
                purpose(purpose),
                null,
                port == null || lifetime == null ? null : new Application(port, lifetime)));
        return ResponseEntity.noContent().build();
    }

    /**
     * As {@link #create}, and merges a change into the start. The body holds three patches against
     * {@code X-Base-Commit}, one after the other: the start with a length of {@code ours}, the common ancestor with a
     * length of {@code ancestor}, and the change to merge.
     */
    @PutMapping("/{runId}/{attempt}/merge")
    public ResponseEntity<ProblemDetail> merge(
            @PathVariable UUID runId,
            @PathVariable int attempt,
            @RequestParam String repository,
            @RequestParam int ours,
            @RequestParam int ancestor,
            @RequestHeader(name = "X-Base-Commit") String baseCommit,
            @RequestBody(required = false) byte[] patches) {
        var bytes = patches == null ? new byte[0] : patches;
        if (ours < 0 || ancestor < 0 || (long) ours + ancestor > bytes.length) {
            var problem = ProblemDetail.forStatusAndDetail(
                    HttpStatus.BAD_REQUEST, "The lengths do not fit the patches in the body");
            return ResponseEntity.badRequest().body(problem);
        }
        push(new CreateSandboxCommand(
                key(runId, attempt),
                repository,
                new Changes(baseCommit, Patch.of(Arrays.copyOfRange(bytes, 0, ours))),
                Purpose.WORK,
                new Merge(
                        Patch.of(Arrays.copyOfRange(bytes, ours, ours + ancestor)),
                        Patch.of(Arrays.copyOfRange(bytes, ours + ancestor, bytes.length)))));
        return ResponseEntity.noContent().build();
    }

    /** The files that the merge of a new sandbox left in conflict. */
    @GetMapping("/{runId}/{attempt}/conflicts")
    public List<String> conflicts(@PathVariable UUID runId, @PathVariable int attempt) {
        DomainQueryResponse<List<String>> response = queries.push(new FindConflictsQuery(key(runId, attempt)));
        return response.getResponse();
    }

    private static Purpose purpose(String name) {
        return switch (name) {
            case "WORK" -> Purpose.WORK;
            case "SCAN" -> Purpose.SCAN;
            case "PREVIEW" -> Purpose.PREVIEW;
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "There is no purpose " + name);
        };
    }

    @PostMapping("/{runId}/{attempt}/commands")
    public CommandResult run(@PathVariable UUID runId, @PathVariable int attempt, @RequestBody Command command) {
        var program = new Program(
                command.arguments(), command.stdin(), command.timeout(), command.maxOutputBytes());
        var result = (ProgramResult) push(new RunProgramCommand(key(runId, attempt), program));
        return new CommandResult(
                result.exitCode(),
                result.stdout(),
                result.stderr(),
                result.truncated(),
                result.timedOut(),
                requests(result.egress()));
    }

    @PostMapping("/{runId}/{attempt}/application")
    public ApplicationStarted startApplication(
            @PathVariable UUID runId, @PathVariable int attempt, @RequestBody dev.asf.execution.api.ApplicationStart start) {
        var started = (StartedApplication) push(new StartApplicationCommand(
                key(runId, attempt), new ApplicationStart(start.command(), start.ready(), start.timeout())));
        return new ApplicationStarted(
                ApplicationStarted.Outcome.valueOf(started.outcome().name()), started.exitCode(), started.output());
    }

    /**
     * Passes one request to the application. Both the request and the answer are the length of a JSON head in four
     * bytes, that head, and the body as it is. The answer is sent on as it arrives; if it breaks off, so does this one.
     */
    @PostMapping(path = "/{runId}/{attempt}/requests", consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    public void request(
            @PathVariable UUID runId,
            @PathVariable int attempt,
            @RequestBody byte[] message,
            HttpServletResponse servlet)
            throws IOException {
        var in = new DataInputStream(new ByteArrayInputStream(message));
        var length = message.length < 4 ? -1 : in.readInt();
        if (length < 0 || length > message.length - 4) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not a request");
        }
        var head = JSON.readValue(in.readNBytes(length), ApplicationWire.RequestHead.class);
        var headers = head.headers().stream().map(h -> new Header(h.name(), h.value())).toList();
        var request = new ApplicationRequest(head.method(), head.path(), headers, in.readAllBytes());
        try (var response = (ApplicationResponse) push(new RequestApplicationCommand(key(runId, attempt), request))) {
            var answer = JSON.writeValueAsBytes(new ApplicationWire.ResponseHead(
                    response.status(),
                    response.headers().stream().map(h -> new HttpHeader(h.name(), h.value())).toList()));
            servlet.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
            var out = servlet.getOutputStream();
            out.write(ByteBuffer.allocate(4).putInt(answer.length).array());
            out.write(answer);
            out.flush();
            var buffer = new byte[64 * 1024];
            for (var read = response.body().read(buffer); read >= 0; read = response.body().read(buffer)) {
                out.write(buffer, 0, read);
                out.flush();
            }
        }
    }

    /** Takes the records, so it is a POST. */
    @PostMapping("/{runId}/{attempt}/egress")
    @SuppressWarnings("unchecked")
    public List<EgressRequest> egress(@PathVariable UUID runId, @PathVariable int attempt) {
        return requests((List<EgressRecord>) push(new DrainEgressCommand(key(runId, attempt))));
    }

    private static List<EgressRequest> requests(List<EgressRecord> records) {
        return records.stream()
                .map(r -> new EgressRequest(r.sequence(), r.time(), r.host(), r.port(), r.decision(), r.reason()))
                .toList();
    }

    @GetMapping("/{runId}/{attempt}/changes")
    public ResponseEntity<byte[]> changes(@PathVariable UUID runId, @PathVariable int attempt) {
        DomainQueryResponse<Changes> response = queries.push(new FindSandboxChangesQuery(key(runId, attempt)));
        if (!response.isSuccess()) {
            return ResponseEntity.noContent().build();
        }
        var changes = response.getResponse();
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header("X-Base-Commit", changes.baseCommit())
                .body(changes.patch().bytes());
    }

    /** The file as raw bytes, or 204 if there is none. */
    @GetMapping("/{runId}/{attempt}/files")
    public ResponseEntity<byte[]> file(
            @PathVariable UUID runId, @PathVariable int attempt, @RequestParam String path) {
        DomainQueryResponse<byte[]> response = queries.push(new ReadSandboxFileQuery(key(runId, attempt), path));
        if (!response.isSuccess()) {
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM).body(response.getResponse());
    }

    @DeleteMapping("/{runId}/{attempt}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void destroy(@PathVariable UUID runId, @PathVariable int attempt) {
        push(new DestroySandboxCommand(key(runId, attempt)));
    }

    @ExceptionHandler
    ProblemDetail onFailure(SandboxFailure e) {
        var status =
                switch (e.reason()) {
                    case REJECTED -> HttpStatus.UNPROCESSABLE_CONTENT;
                    case LOST -> HttpStatus.GONE;
                    case UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
                };
        return ProblemDetail.forStatusAndDetail(status, e.getMessage());
    }

    private Object push(DomainCommand command) {
        var response = commands.push(command);
        if (!response.isSuccess()) {
            throw new IllegalStateException(String.valueOf(response.getResponse()));
        }
        return response.getResponse();
    }

    private static SandboxKey key(UUID runId, int attempt) {
        return new SandboxKey(new RunId(runId), attempt);
    }
}
