package dev.asf.changedelivery.core.application.requestreleasedraft;

import dev.asf.agentexecution.api.AgentTask;
import dev.asf.agentexecution.api.RunApi;
import dev.asf.agentexecution.api.Specification;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.changedelivery.core.ReleaseEvidence;
import dev.asf.changedelivery.core.ReleaseNotesTask;
import dev.asf.changedelivery.core.ReleaseRefusedException;
import dev.asf.changedelivery.core.domain.model.ReleaseDraft;
import dev.asf.changedelivery.core.domain.model.ReleaseState;
import dev.asf.changedelivery.core.domain.port.ReleaseDraftRepository;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Clock;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** The release stays usable meanwhile, and its notes are not touched. */
public class RequestReleaseDraftCommandHandler extends DomainCommandHandler<RequestReleaseDraftCommand> {

    /** The agent role that drafts, and the stage under which its run and what it writes are stored. */
    public static final String ROLE = "release-writer";

    private static final String STAGE = "release-notes";

    private final ReleaseRepository releases;
    private final ReleaseDraftRepository drafts;
    private final ReleaseEvidence evidence;
    private final StageResults results;
    private final RunApi runs;
    private final Clock clock;

    public RequestReleaseDraftCommandHandler(
            ReleaseRepository releases,
            ReleaseDraftRepository drafts,
            ReleaseEvidence evidence,
            StageResults results,
            RunApi runs,
            Clock clock) {
        this.releases = releases;
        this.drafts = drafts;
        this.evidence = evidence;
        this.results = results;
        this.runs = runs;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(RequestReleaseDraftCommand command) {
        var release = releases.find(command.project(), command.number())
                .orElseThrow(() -> new ReleaseRefusedException(
                        ReleaseRefusedException.Reason.NOT_FOUND, "There is no release " + command.number()));
        if (release.state() != ReleaseState.DRAFT || release.reading()) {
            throw ReleaseRefusedException.conflict("Notes are drafted for a draft whose commits were read");
        }
        var items = evidence.of(release);
        if (items.isEmpty()) {
            throw ReleaseRefusedException.conflict("The release holds no work item that an agent could describe");
        }
        if (drafts.latest(command.project(), command.number())
                .filter(draft -> draft.state() == ReleaseDraft.State.RUNNING)
                .isPresent()) {
            throw drafting();
        }
        var id = UUID.randomUUID();
        var task = ReleaseNotesTask.of(items, workItem -> {
            var versions = results.specifications(workItem);
            return versions.stream().reduce((_, later) -> later).map(Specification::summary).orElse("");
        });
        try {
            runs.requestProposal(new RunId(id), new AgentTask(new WorkItemId(id), STAGE, ROLE, "", task));
        } catch (IllegalStateException e) {
            // Such as a factory whose configuration lacks the agent. A release works without it.
            throw ReleaseRefusedException.conflict(e.getMessage());
        }
        if (!drafts.insert(ReleaseDraft.requested(
                id, command.project(), command.number(), command.person(), clock.instant()))) {
            throw drafting();
        }
        return DomainCommandResponse.successResponse(command.number());
    }

    private static ReleaseRefusedException drafting() {
        return ReleaseRefusedException.conflict("An agent drafts the notes of this release already");
    }
}
