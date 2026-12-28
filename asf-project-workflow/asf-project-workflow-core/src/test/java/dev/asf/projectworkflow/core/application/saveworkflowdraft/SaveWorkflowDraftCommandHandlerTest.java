package dev.asf.projectworkflow.core.application.saveworkflowdraft;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.ProjectFixtures.InMemoryWorkflowDrafts;
import dev.asf.projectworkflow.core.WorkflowRefusal;
import dev.asf.projectworkflow.core.application.InMemoryWorkflowDefinitions;
import dev.asf.projectworkflow.core.domain.model.DraftContent;
import dev.asf.projectworkflow.core.domain.model.Rework;
import dev.asf.projectworkflow.core.domain.model.Stage;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.model.WorkflowResult;
import java.time.Clock;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SaveWorkflowDraftCommandHandlerTest {

    private static final WorkflowRef SIMPLE = new WorkflowRef("simple", "1.0.0");
    private static final WorkflowRef REVIEW = new WorkflowRef("review", "1.0.0");

    private final InMemoryWorkflowDrafts drafts = new InMemoryWorkflowDrafts();
    private final InMemoryWorkflowDefinitions published = new InMemoryWorkflowDefinitions();
    private final SaveWorkflowDraftCommandHandler handler =
            new SaveWorkflowDraftCommandHandler(drafts, published, Clock.systemUTC());

    SaveWorkflowDraftCommandHandlerTest() {
        published.add(List.of(
                new WorkflowDefinition(SIMPLE, List.of(new Stage("implement", "coder"))),
                new WorkflowDefinition(REVIEW, List.of(new Stage("review", "reviewer")), WorkflowResult.REVIEW)));
    }

    @Test
    void keepsAnIncompleteDraftAndCountsItsRevisions() {
        var content = content(new Stage(null, null));

        assertEquals(1, save("simple", SIMPLE, content, 0).getResponse());
        assertEquals(2, save("simple", SIMPLE, content, 1).getResponse());
        assertEquals(content, drafts.drafts.get("simple").content());
    }

    @Test
    void refusesTheSecondOfTwoSavesOfOneRevision() {
        save("simple", SIMPLE, content(), 0);

        refused(save("simple", SIMPLE, content(), 0), WorkflowRefusal.Reason.OUTDATED, "ann changed the draft");
    }

    @Test
    void refusesWhatIsTooMuch() {
        refused(
                save("simple", SIMPLE, content(Collections.nCopies(21, new Stage("a", "coder")).toArray(Stage[]::new)), 0),
                WorkflowRefusal.Reason.INVALID,
                "at most 20 stages");
        refused(
                save("simple", SIMPLE, content(new Stage("a", "coder", new Rework("a", 11))), 0),
                WorkflowRefusal.Reason.INVALID,
                "at most 10 rework rounds");
        refused(
                save("simple", SIMPLE, content(new Stage("a".repeat(70_000), "coder")), 0),
                WorkflowRefusal.Reason.INVALID,
                "64 KB");
        assertTrue(drafts.drafts.isEmpty());
    }

    @Test
    void refusesABaseThatResultsInAReviewOrDoesNotExist() {
        refused(save("review", REVIEW, content(), 0), WorkflowRefusal.Reason.INVALID, "results in a review");
        refused(
                save("simple", new WorkflowRef("simple", "9.0.0"), content(), 0),
                WorkflowRefusal.Reason.INVALID,
                "There is no version");
    }

    @Test
    void takesANameThatNoOtherWorkflowHas() {
        assertTrue(save("team-flow", SIMPLE, content(), 0).isSuccess());
        refused(save("review", SIMPLE, content(), 0), WorkflowRefusal.Reason.INVALID, "There is a workflow 'review'");
        refused(save("Team", SIMPLE, content(), 0), WorkflowRefusal.Reason.INVALID, "lower-case");
    }

    private org.albertsanso.commons.command.DomainCommandResponse save(
            String name, WorkflowRef base, DraftContent content, int revision) {
        return handler.handle(
                new SaveWorkflowDraftCommand(name, base, "Title", "Use", content, Set.of(), revision, "ann"));
    }

    private static DraftContent content(Stage... stages) {
        return new DraftContent(List.of(stages), null, null);
    }

    private static void refused(
            org.albertsanso.commons.command.DomainCommandResponse response,
            WorkflowRefusal.Reason reason,
            String message) {
        var refusal = (WorkflowRefusal) response.getResponse();
        assertEquals(reason, refusal.reason());
        assertTrue(refusal.message().contains(message), refusal.message());
    }
}
