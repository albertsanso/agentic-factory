package dev.asf.governance.core.application.drawmergesample;

import dev.asf.governance.core.domain.model.MergeSample;
import dev.asf.governance.core.domain.port.MergeSampleRepository;
import dev.asf.projectworkflow.api.ProjectView;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.workmanagement.api.WorkItemApi;
import java.time.Clock;
import java.util.random.RandomGenerator;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class DrawMergeSampleCommandHandler extends DomainCommandHandler<DrawMergeSampleCommand> {

    private final MergeSampleRepository samples;
    private final WorkItemApi workItems;
    private final Projects projects;
    private final RandomGenerator random;
    private final Clock clock;

    /** {@code random} must be one whose numbers nobody can foresee. */
    public DrawMergeSampleCommandHandler(
            MergeSampleRepository samples,
            WorkItemApi workItems,
            Projects projects,
            RandomGenerator random,
            Clock clock) {
        this.samples = samples;
        this.workItems = workItems;
        this.projects = projects;
        this.random = random;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(DrawMergeSampleCommand command) {
        if (command.automatic() && samples.find(command.workItemId()).isEmpty()) {
            var workItem = workItems.find(command.workItemId())
                    .orElseThrow(() -> new IllegalStateException("There is no work item " + command.workItemId()));
            // A project that turned automatic merging off since has everything reviewed that still merged.
            var share = projects.find(workItem.project())
                    .map(ProjectView::automaticMerge)
                    .map(ProjectView.AutomaticMerge::reviewShare)
                    .orElse(100);
            samples.insertIfAbsent(MergeSample.draw(
                    command.workItemId(),
                    workItem.project(),
                    workItem.requester(),
                    command.mergeCommit(),
                    clock.instant(),
                    random.nextInt(100) < share));
        }
        return DomainCommandResponse.successResponse(command.workItemId());
    }
}
