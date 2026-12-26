package dev.asf.llmgateway.core.application.completeconversation;

import dev.asf.agentexecution.api.ModelCallUsage;
import dev.asf.llmgateway.core.ModelFailure;
import dev.asf.llmgateway.core.Redactor;
import dev.asf.llmgateway.core.RunAllowance;
import dev.asf.llmgateway.core.TranscriptContent;
import dev.asf.llmgateway.core.UsageRecorder;
import dev.asf.llmgateway.core.domain.model.ModelAnswer;
import dev.asf.llmgateway.core.domain.model.ModelRoute;
import dev.asf.llmgateway.core.domain.port.ModelProvider;
import dev.asf.toolgateway.api.ExternalToolName;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Refuses a call of a run without budget, redacts the conversation, sends it to the model of the run's agent
 * version, puts the real values back into the calls of built-in tools in the answer and records what the call used.
 * The output limit is the same for every run: it protects the gateway. So is the size at which a conversation is
 * summarised, which applies only to calls that allow it; 0 turns it off.
 */
public class CompleteConversationCommandHandler extends DomainCommandHandler<CompleteConversationCommand> {

    private final ModelProvider provider;
    private final int maxOutputTokens;
    private final int compactAtTokens;

    private final UsageRecorder usage;

    private final RunAllowance allowance;

    private final Redactor redactor;

    public CompleteConversationCommandHandler(
            ModelProvider provider,
            int maxOutputTokens,
            int compactAtTokens,
            UsageRecorder usage,
            RunAllowance allowance,
            Redactor redactor) {
        this.redactor = redactor;
        this.provider = provider;
        this.maxOutputTokens = maxOutputTokens;
        this.compactAtTokens = compactAtTokens;
        this.usage = usage;
        this.allowance = allowance;
    }

    @Override
    public DomainCommandResponse handle(CompleteConversationCommand command) {
        var runId = command.request().runId();
        var chosen = allowance.require(runId);
        var route = new ModelRoute(
                chosen.model(),
                chosen.effort(),
                maxOutputTokens,
                command.request().mayCompact() && compactAtTokens > 0 ? compactAtTokens : null);
        var redacted = redact(command);
        try {
            var answer = provider.complete(route, redacted.request());
            var content = content(redacted, answer);
            allowance.spent(runId, usage.record(runId, answer.usages(), redacted.redactions(), content));
            return DomainCommandResponse.successResponse(restored(answer, redacted.mapping()));
        } catch (ModelFailure e) {
            // An answer that broke off is billed for what it used.
            if (!e.usages().isEmpty()) {
                allowance.spent(runId, usage.record(runId, e.usages(), redacted.redactions(), content(redacted, null)));
            }
            throw e;
        }
    }

    /**
     * What the call said, for the transcript: the new turns as they were sent, and a copy of the answer in which
     * the secrets that the model wrote itself are replaced. Never fails the call: nothing has left the factory, so
     * a failure here only leaves the content out, with the class of the exception as the reason.
     */
    private ModelCallUsage.Content content(Redactor.Redacted redacted, ModelAnswer answer) {
        try {
            var copy = answer == null
                    ? null
                    : redactor.redactAnswer(
                            redacted.mapping(), answer.reasoning(), answer.text(), answer.toolCalls());
            return TranscriptContent.of(redacted.request(), answer, copy);
        } catch (RuntimeException | StackOverflowError e) {
            return TranscriptContent.omitted(redacted.request(), "content not recorded (" + e.getClass().getName() + ")");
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

    /** Only the parsed calls of built-in tools get the real values; {@code turn} and {@code text} keep the placeholders. */
    private static ModelAnswer restored(ModelAnswer answer, Redactor.Mapping mapping) {
        return new ModelAnswer(
                answer.text(),
                answer.toolCalls().stream()
                        // What goes to an external tool leaves the factory, so it keeps the placeholders.
                        .map(call -> ExternalToolName.isExternal(call.name()) ? call : mapping.restore(call))
                        .toList(),
                answer.turn(),
                answer.outcome(),
                answer.model(),
                answer.inputTokens(),
                answer.outputTokens(),
                answer.usages(),
                answer.reasoning());
    }
}
