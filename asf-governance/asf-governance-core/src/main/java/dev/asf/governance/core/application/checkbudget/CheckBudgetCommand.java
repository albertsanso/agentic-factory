package dev.asf.governance.core.application.checkbudget;

import dev.asf.platform.kernel.RunId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * Answers with a {@code BudgetStatus}, or fails if there is no such run. A command, because it stores the budget
 * of a work item at its first check and records when one is used up.
 */
public class CheckBudgetCommand extends DomainCommand {

    private final RunId runId;

    public CheckBudgetCommand(RunId runId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.runId = runId;
    }

    public RunId runId() {
        return runId;
    }
}
