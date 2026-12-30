package dev.asf.changedelivery.core.application.withdrawstatement;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Takes a statement back. */
public class WithdrawStatementCommand extends DomainCommand {

    private final String project;
    private final int number;
    private final int revision;
    private final UUID statement;
    private final String person;

    public WithdrawStatementCommand(
            String project,
            int number,
            int revision,
            UUID statement,
            String person) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.number = number;
        this.revision = revision;
        this.statement = statement;
        this.person = person;
    }

    public String project() {
        return project;
    }

    public int number() {
        return number;
    }

    public int revision() {
        return revision;
    }

    public UUID statement() {
        return statement;
    }

    public String person() {
        return person;
    }
}
