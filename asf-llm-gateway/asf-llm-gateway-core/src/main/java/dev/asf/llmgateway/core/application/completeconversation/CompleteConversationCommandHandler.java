package dev.asf.llmgateway.core.application.completeconversation;

import dev.asf.llmgateway.core.ModelFailure;
import dev.asf.llmgateway.core.Redactor;
import dev.asf.llmgateway.core.RunAllowance;
import dev.asf.llmgateway.core.UsageRecorder;
import dev.asf.llmgateway.core.domain.model.ModelAnswer;
import dev.asf.llmgateway.core.domain.model.ModelRoute;
import dev.asf.llmgateway.core.domain.port.ModelProvider;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Refuses a call of a run without budget, redacts the conversation, sends it to the model of the run's agent
 * version, puts the real values back into the tool calls of the answer and records what the call used. The
 * output limit is the same for every run: it protects the gateway.
 */
public class CompleteConversationCommandHandler extends DomainCommandHandler<CompleteConversationCommand> {

    private final ModelProvider provider;
    private final int maxOutputTokens;

    private final UsageRecorder usage;

    private final RunAllowance allowance;

    private final Redactor redactor;

    public CompleteConversationCommandHandler(
            ModelProvider provider,
            int maxOutputTokens,
            UsageRecorder usage,
            RunAllowance allowance,
            Redactor redactor) {
        this.redactor = redactor;
        this.provider = provider;
        this.maxOutputTokens = maxOutputTokens;
        this.usage = usage;
        this.allowance = allowance;
    }

    @Override
    public DomainCommandResponse handle(CompleteConversationCommand command) {
        var runId = command.request().runId();
        var chosen = allowance.require(runId);
        var route = new ModelRoute(chosen.model(), chosen.effort(), maxOutputTokens);
        var redacted = redact(command);
        try {
            var answer = provider.complete(route, redacted.request());
            allowance.spent(runId, usage.record(runId, answer.usages(), redacted.redactions()));
            return DomainCommandResponse.successResponse(restored(answer, redacted.mapping()));
        } catch (ModelFailure e) {
            // An answer that broke off is billed for what it used.
            if (!e.usages().isEmpty()) {
                allowance.spent(runId, usage.record(runId, e.usages(), redacted.redactions()));
            }
            throw e;
        }
    }

    /** Nothing is sent if this fails. The failure names only the class: its message could quote the content. */
    private Redactor.Redacted redact(CompleteConversationCommand command) {
        try {
            return redactor.redact(command.request());
        } catch (RuntimeException | StackOverflowError e) {
            throw new ModelFailure(
                    "Redaction failed (" + e.getClass().getName() + "): nothing was sent to the model", false, null);
        }
    }

    /** Only the parsed tool calls get the real values; {@code turn} and {@code text} keep the placeholders. */
    private static ModelAnswer restored(ModelAnswer answer, Redactor.Mapping mapping) {
        return new ModelAnswer(
                answer.text(),
                answer.toolCalls().stream().map(mapping::restore).toList(),
                answer.turn(),
                answer.outcome(),
                answer.model(),
                answer.inputTokens(),
                answer.outputTokens(),
                answer.usages());
    }
}
