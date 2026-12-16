package dev.asf.agentexecution.core.application.admittoolcall;

import dev.asf.agentexecution.core.ToolCallAdmission;
import dev.asf.agentexecution.core.domain.model.ToolCall;
import dev.asf.agentexecution.core.domain.model.ToolCallDecision;
import dev.asf.agentexecution.core.domain.model.ToolCallOutcome;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import dev.asf.agentexecution.core.domain.port.ToolCallRepository;
import java.time.Clock;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * A repeat of a key is answered from the first call, without counting. Every other call is counted and
 * recorded, also a denied one.
 */
public class AdmitToolCallCommandHandler extends DomainCommandHandler<AdmitToolCallCommand> {

    private final RunRepository runs;
    private final ToolCallRepository calls;
    private final Clock clock;

    public AdmitToolCallCommandHandler(RunRepository runs, ToolCallRepository calls, Clock clock) {
        this.runs = runs;
        this.calls = calls;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(AdmitToolCallCommand command) {
        if (runs.find(command.runId()).isEmpty()) {
            return DomainCommandResponse.failResponse("Unknown run " + command.runId());
        }
        return DomainCommandResponse.successResponse(
                calls.inAttempt(command.runId(), command.attempt(), () -> admit(command)));
    }

    private ToolCallAdmission admit(AdmitToolCallCommand command) {
        if (command.callId() != null) {
            var earlier = calls.findByCallId(command.runId(), command.attempt(), command.callId());
            if (earlier.isPresent()) {
                return repeatOf(earlier.get());
            }
        }
        var reason = calls.countOfAttempt(command.runId(), command.attempt()) >= command.limit()
                ? "You have reached the limit of %d tool calls for this run attempt".formatted(command.limit())
                : command.denialReason();
        var id = UUID.randomUUID();
        if (reason != null) {
            calls.insert(ToolCall.denied(
                    id,
                    command.runId(),
                    command.attempt(),
                    command.callId(),
                    command.tool(),
                    command.arguments(),
                    reason,
                    clock.instant()));
            return new ToolCallAdmission.Denied(reason);
        }
        calls.insert(ToolCall.allowed(
                id,
                command.runId(),
                command.attempt(),
                command.callId(),
                command.tool(),
                command.arguments(),
                clock.instant()));
        return new ToolCallAdmission.Admitted(id);
    }

    private ToolCallAdmission repeatOf(ToolCall earlier) {
        if (earlier.decision() == ToolCallDecision.DENIED) {
            return new ToolCallAdmission.Denied(earlier.reason());
        }
        // A tool that broke may have done part of its work, and left no result.
        if (earlier.outcome() != ToolCallOutcome.OK && earlier.outcome() != ToolCallOutcome.ERROR) {
            return new ToolCallAdmission.Unknown();
        }
        // The result is gone once the attempt has ended.
        return calls.result(earlier.id())
                .<ToolCallAdmission>map(result -> new ToolCallAdmission.Replay(
                        result, earlier.outcome() == ToolCallOutcome.ERROR))
                .orElseGet(ToolCallAdmission.Unknown::new);
    }
}
