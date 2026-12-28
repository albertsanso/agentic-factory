package dev.asf.projectworkflow.core.application.saveworkflowdraft;

import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.domain.model.DraftContent;
import java.time.ZonedDateTime;
import java.util.Set;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Keeps the draft of a workflow, in place of the revision that was read; 0 for a new one. Answers with the new revision,
 * or fails with a {@code WorkflowRefusal}. */
public class SaveWorkflowDraftCommand extends DomainCommand {

    private final String name;
    private final WorkflowRef base;
    private final String title;
    private final String use;
    private final DraftContent content;
    private final Set<String> projects;
    private final int revision;
    private final String actor;

    public SaveWorkflowDraftCommand(String name, WorkflowRef base, String title, String use, DraftContent content, Set<String> projects, int revision, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.name = name;
        this.base = base;
        this.title = title;
        this.use = use;
        this.content = content;
        this.projects = projects;
        this.revision = revision;
        this.actor = actor;
    }

    public String name() {
        return name;
    }

    public WorkflowRef base() {
        return base;
    }

    public String title() {
        return title;
    }

    public String use() {
        return use;
    }

    public DraftContent content() {
        return content;
    }

    public Set<String> projects() {
        return projects;
    }

    public int revision() {
        return revision;
    }

    public String actor() {
        return actor;
    }
}
