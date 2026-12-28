package dev.asf.projectworkflow.core.application.saveworkflowdraft;

import dev.asf.projectworkflow.core.WorkflowRefusal;
import dev.asf.projectworkflow.core.WorkflowRefusal.Reason;
import dev.asf.projectworkflow.core.domain.model.WorkflowDraft;
import dev.asf.projectworkflow.core.domain.model.WorkflowResult;
import dev.asf.projectworkflow.core.domain.port.WorkflowDefinitionRepository;
import dev.asf.projectworkflow.core.domain.port.WorkflowDraftRepository;
import java.time.Clock;
import java.util.regex.Pattern;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class SaveWorkflowDraftCommandHandler extends DomainCommandHandler<SaveWorkflowDraftCommand> {

    /** As definitions write their names. */
    private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9]*(-[a-z0-9]+)*");

    private static final int MAX_NAME = 100;
    private static final int MAX_TEXT = 2000;

    private final WorkflowDraftRepository drafts;
    private final WorkflowDefinitionRepository published;
    private final Clock clock;

    public SaveWorkflowDraftCommandHandler(
            WorkflowDraftRepository drafts, WorkflowDefinitionRepository published, Clock clock) {
        this.drafts = drafts;
        this.published = published;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(SaveWorkflowDraftCommand command) {
        var name = command.name();
        if (name.length() > MAX_NAME || !NAME.matcher(name).matches()) {
            return invalid("The name '%s' must be lower-case words with hyphens".formatted(name));
        }
        var base = published.find(command.base()).orElse(null);
        if (base == null) {
            return invalid("There is no version %s to start from".formatted(command.base()));
        }
        if (base.result() != WorkflowResult.CHANGE) {
            return invalid("%s results in a %s: only a workflow that results in a change can be edited"
                    .formatted(command.base(), base.result().text()));
        }
        if (!name.equals(command.base().name()) && !published.versions(name).isEmpty()) {
            return invalid("There is a workflow '%s' already: a draft of it starts from one of its versions"
                    .formatted(name));
        }
        if (tooLong(command.title()) || tooLong(command.use())) {
            return invalid("The title and the use of a workflow hold at most %d characters".formatted(MAX_TEXT));
        }
        var excess = command.content().excess();
        if (excess != null) {
            return invalid(excess);
        }
        var draft = new WorkflowDraft(
                name,
                command.base(),
                command.title(),
                command.use(),
                command.content(),
                new java.util.TreeSet<>(command.projects()),
                command.revision() + 1,
                command.actor(),
                clock.instant());
        if (drafts.save(draft)) {
            return DomainCommandResponse.successResponse(draft.revision());
        }
        var message = drafts.find(name)
                .map(stored -> "%s changed the draft of '%s' after you had read it: read it again"
                        .formatted(stored.changedBy(), name))
                .orElseGet(() -> "The draft of '%s' was published or deleted after you had read it".formatted(name));
        return DomainCommandResponse.failResponse(new WorkflowRefusal(Reason.OUTDATED, message));
    }

    private static boolean tooLong(String text) {
        return text != null && text.length() > MAX_TEXT;
    }

    private static DomainCommandResponse invalid(String message) {
        return DomainCommandResponse.failResponse(new WorkflowRefusal(Reason.INVALID, message));
    }
}
