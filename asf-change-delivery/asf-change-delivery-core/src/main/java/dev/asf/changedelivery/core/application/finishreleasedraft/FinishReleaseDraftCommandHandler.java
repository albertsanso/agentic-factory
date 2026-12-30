package dev.asf.changedelivery.core.application.finishreleasedraft;

import dev.asf.agentexecution.api.ReleaseNotes;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.changedelivery.core.domain.model.Release;
import dev.asf.changedelivery.core.domain.model.ReleaseDraft;
import dev.asf.changedelivery.core.domain.port.ReleaseDraftRepository;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import dev.asf.platform.kernel.WorkItemId;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.stream.Collectors;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Only the factory knows the release, so it checks the content of a draft here: one that names a work item that the
 * release does not hold is rejected as a whole. The notes of the release are not touched.
 */
public class FinishReleaseDraftCommandHandler extends DomainCommandHandler<FinishReleaseDraftCommand> {

    private final ReleaseRepository releases;
    private final ReleaseDraftRepository drafts;
    private final StageResults results;

    public FinishReleaseDraftCommandHandler(
            ReleaseRepository releases, ReleaseDraftRepository drafts, StageResults results) {
        this.releases = releases;
        this.drafts = drafts;
        this.results = results;
    }

    @Override
    public DomainCommandResponse handle(FinishReleaseDraftCommand command) {
        drafts.find(command.draftId())
                .filter(draft -> draft.state() == ReleaseDraft.State.RUNNING)
                .ifPresent(draft -> drafts.end(ended(draft, command.failure())));
        return DomainCommandResponse.successResponse(command.draftId());
    }

    private ReleaseDraft ended(ReleaseDraft draft, String failure) {
        if (failure != null) {
            return draft.failed(failure);
        }
        var written = results.releaseNotes(new WorkItemId(draft.id())).orElse(null);
        if (written == null) {
            return draft.failed("The agent left no draft");
        }
        var held = releases.find(draft.project(), draft.number()).map(Release::workItems).orElseThrow().stream()
                .collect(Collectors.toMap(
                        id -> id.value().toString(), id -> id, (first, _) -> first,
                        LinkedHashMap<String, WorkItemId>::new));
        var named = new LinkedHashSet<WorkItemId>();
        for (var section : written.sections()) {
            for (var entry : section.entries()) {
                for (var id : entry.workItems()) {
                    var workItem = held.get(id.strip());
                    if (workItem == null) {
                        return draft.failed("The draft names a work item that the release does not hold");
                    }
                    named.add(workItem);
                }
            }
        }
        var text = text(written);
        return text.length() > Release.MAX_NOTES
                ? draft.failed("The draft is longer than notes can be")
                : draft.ready(text, List.copyOf(named));
    }

    private static String text(ReleaseNotes notes) {
        var text = new StringBuilder(notes.summary().strip());
        for (var section : notes.sections()) {
            if (section.entries().isEmpty()) {
                continue;
            }
            text.append("\n\n").append(section.title().strip());
            section.entries().forEach(entry -> text.append("\n- ").append(entry.text().strip()));
        }
        return text.toString();
    }
}
