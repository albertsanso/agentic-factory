package dev.asf.changedelivery.core.application.statestatement;

import java.util.List;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** A statement of a person about open points of a draft. */
public class StateStatementCommand extends DomainCommand {

    private final String project;
    private final int number;
    private final int revision;
    private final String text;
    private final List<String> covers;
    private final String person;

    public StateStatementCommand(
            String project,
            int number,
            int revision,
            String text,
            List<String> covers,
            String person) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.number = number;
        this.revision = revision;
        this.text = text;
        this.covers = covers;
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

    public String text() {
        return text;
    }

    public List<String> covers() {
        return covers;
    }

    public String person() {
        return person;
    }
}
