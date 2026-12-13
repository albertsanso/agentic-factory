package dev.asf.llmgateway.core.application.completeconversation;

import dev.asf.llmgateway.core.domain.model.ModelAnswer;
import dev.asf.llmgateway.core.domain.model.ModelRequest;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Answers with {@link ModelAnswer}. A command, because every call is billed. */
public class CompleteConversationCommand extends DomainCommand {

    private final ModelRequest request;

    public CompleteConversationCommand(ModelRequest request) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.request = request;
    }

    public ModelRequest request() {
        return request;
    }
}
