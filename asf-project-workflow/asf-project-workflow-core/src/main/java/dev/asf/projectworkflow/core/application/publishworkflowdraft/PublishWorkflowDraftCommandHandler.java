package dev.asf.projectworkflow.core.application.publishworkflowdraft;

import dev.asf.execution.api.SandboxException;
import dev.asf.projectworkflow.core.DraftCheck;
import dev.asf.projectworkflow.core.DraftChecks;
import dev.asf.projectworkflow.core.DraftDefinition;
import dev.asf.projectworkflow.core.PublishedWorkflow;
import dev.asf.projectworkflow.core.WorkflowRefusal;
import dev.asf.projectworkflow.core.WorkflowRefusal.Reason;
import dev.asf.projectworkflow.core.domain.model.NextWorkflow;
import dev.asf.projectworkflow.core.domain.model.Project;
import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import dev.asf.projectworkflow.core.domain.model.WorkflowDraft;
import dev.asf.projectworkflow.core.domain.model.WorkflowPublication;
import dev.asf.projectworkflow.core.domain.port.People;
import dev.asf.projectworkflow.core.domain.port.ProjectRepository;
import dev.asf.projectworkflow.core.domain.port.WorkflowDefinitionRepository;
import dev.asf.projectworkflow.core.domain.port.WorkflowDraftRepository;
import dev.asf.projectworkflow.core.domain.port.WorkflowPublications;
import dev.asf.workmanagement.api.IterationApi;
import java.time.Clock;
import java.util.ArrayList;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** Checks everything again, and has it stored together. */
public class PublishWorkflowDraftCommandHandler extends DomainCommandHandler<PublishWorkflowDraftCommand> {

    /** Fixed, as for the risk class of a project: a setting for it would be a way around it. */
    private static final String SECURITY = "security";

    private static final int MAX_REASON = 2000;
    private static final int ATTEMPTS = 3;

    private final WorkflowDraftRepository drafts;
    private final WorkflowDefinitionRepository published;
    private final DraftChecks checks;
    private final ProjectRepository projects;
    private final People people;
    private final IterationApi iterations;
    private final WorkflowPublications publications;
    private final Clock clock;

    public PublishWorkflowDraftCommandHandler(
            WorkflowDraftRepository drafts,
            WorkflowDefinitionRepository published,
            DraftChecks checks,
            ProjectRepository projects,
            People people,
            IterationApi iterations,
            WorkflowPublications publications,
            Clock clock) {
        this.drafts = drafts;
        this.published = published;
        this.checks = checks;
        this.projects = projects;
        this.people = people;
        this.iterations = iterations;
        this.publications = publications;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(PublishWorkflowDraftCommand command) {
        var draft = drafts.find(command.name()).orElse(null);
        if (draft == null) {
            return refuse(Reason.UNKNOWN, "There is no draft of a workflow '%s'".formatted(command.name()));
        }
        if (draft.revision() != command.revision()) {
            return outdated(draft);
        }
        var reason = command.reason() == null ? "" : command.reason().strip();
        if (reason.isEmpty() || reason.length() > MAX_REASON) {
            return refuse(Reason.INVALID, "A publication needs a reason of at most %d characters".formatted(MAX_REASON));
        }
        for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
            DraftCheck check;
            try {
                check = checks.check(draft);
            } catch (SandboxException e) {
                return refuse(Reason.UNAVAILABLE, "The repositories cannot be checked at the moment. Try again later.");
            }
            if (!check.publishable()) {
                return refuse(Reason.INVALID, String.join("; ", check.refusals()));
            }
            var lessControl = check.difference().lessControl();
            // By the user configuration, not by a project.
            if (!lessControl.isEmpty()
                    && people.find(command.actor())
                            .filter(person -> person.approverRoles().contains(SECURITY))
                            .isEmpty()) {
                return refuse(Reason.NEEDS_SECURITY, ("This version has less control than %s: %s. Publishing it needs "
                                + "an operator who also has the approver role '%s'")
                        .formatted(draft.base(), String.join("; ", lessControl), SECURITY));
            }
            var definition = DraftDefinition.of(draft, published).definition();
            var moved = new ArrayList<Project>();
            var answer = new ArrayList<PublishedWorkflow.Moved>();
            for (var key : draft.projects()) {
                var project = projects.find(new ProjectKey(key)).orElseThrow();
                var waits = iterations.running(key).isPresent();
                if (waits) {
                    project.await(new NextWorkflow(definition.ref(), command.actor()));
                } else {
                    project.change(project.settings().withWorkflow(definition.ref()), command.actor());
                }
                moved.add(project);
                answer.add(new PublishedWorkflow.Moved(key, waits));
            }
            var publication = new WorkflowPublication(
                    definition.ref(),
                    draft.base(),
                    stripped(draft.title()),
                    stripped(draft.use()),
                    command.actor(),
                    clock.instant(),
                    reason,
                    check.difference(),
                    null,
                    null,
                    null);
            switch (publications.publish(definition, publication, draft.revision(), moved)) {
                case STORED -> {
                    return DomainCommandResponse.successResponse(new PublishedWorkflow(definition.ref(), answer));
                }
                case DRAFT_CHANGED -> {
                    return drafts.find(command.name()).map(this::outdated).orElseGet(() -> refuse(
                            Reason.OUTDATED,
                            "The draft of '%s' was published or deleted after you had read it".formatted(command.name())));
                }
                case PROJECT_CHANGED -> {
                    return refuse(Reason.OUTDATED, "A project changed while the version was published: try again");
                }
                case VERSION_TAKEN -> {
                    // The next number, after everything is checked once more.
                }
            }
        }
        return refuse(Reason.OUTDATED, "Other versions were published at the same time: try again");
    }

    private static String stripped(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }

    private DomainCommandResponse outdated(WorkflowDraft draft) {
        return refuse(Reason.OUTDATED, "%s changed the draft of '%s' after you had read it: read it again"
                .formatted(draft.changedBy(), draft.name()));
    }

    private static DomainCommandResponse refuse(Reason reason, String message) {
        return DomainCommandResponse.failResponse(new WorkflowRefusal(reason, message));
    }
}
